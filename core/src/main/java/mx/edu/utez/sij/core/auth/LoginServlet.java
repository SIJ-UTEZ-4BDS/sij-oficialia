package mx.edu.utez.sij.core.auth;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import mx.edu.utez.sij.core.config.ConexionMySQL;
import mx.edu.utez.sij.core.util.JsonResponseUtil;
import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;

@WebServlet(urlPatterns = {"/api/auth/login", "/api/auth/session"})
public class LoginServlet extends HttpServlet {

    private static final int MAX_INTENTOS = 3;
    private static final long DURACION_BLOQUEO_MS = 30L * 60 * 1000;

    public static String resolveModuleViewPath(String rol) {
        if (rol == null) return "views/dashboard/index.html";
        if (rol.contains("OFICIALIA")) return "views/oficialia/panel.html";
        if (rol.contains("AUDIENCIA") || rol.contains("SALA")) return "views/audiencias/index.html";
        if (rol.contains("PERITO")) return "views/peritos/index.html";
        if (rol.contains("TOCA") || rol.contains("MAGISTRADO")) return "views/tocas/index.html";
        return "views/dashboard/index.html";
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession session = req.getSession(false);

        if (session == null || session.getAttribute("idUsuario") == null) {
            JsonResponseUtil.sendMessage(
                    resp, HttpServletResponse.SC_UNAUTHORIZED, false, "Sesión no activa");
            return;
        }

        String rol = (String) session.getAttribute("rol");
        Map<String, Object> data = new HashMap<>();
        data.put("ok", true);
        data.put("idUsuario", session.getAttribute("idUsuario"));
        data.put("claveEmpleado", session.getAttribute("claveEmpleado"));
        data.put("nombreCompleto", session.getAttribute("nombreCompleto"));
        data.put("correo", session.getAttribute("correo"));
        data.put("rol", rol);
        data.put("idJuzgado", session.getAttribute("idJuzgado"));
        data.put("nombreJuzgado", session.getAttribute("nombreJuzgado"));
        data.put("rutaModulo", "../../" + resolveModuleViewPath(rol));

        JsonResponseUtil.sendJson(resp, HttpServletResponse.SC_OK, data);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String identificador = req.getParameter("usuario");
        String password = req.getParameter("password");

        if (identificador == null || password == null
                || identificador.isBlank() || password.isBlank()) {
            JsonResponseUtil.sendMessage(
                    resp, HttpServletResponse.SC_BAD_REQUEST, false,
                    "Ingrese su clave/correo y contraseña.");
            return;
        }

        String sql = """
                SELECT u.id_usuario, u.clave_empleado, u.nombre_completo,
                       u.correo, u.password, u.rol, u.id_juzgado,
                       u.intentos_fallidos, u.bloqueado_hasta, u.activo,
                       COALESCE(
                           CONCAT(j.numero_juzgado, ' - ', j.nombre_juzgado),
                           'Consejo de la Judicatura (Global)'
                       ) AS nombre_juzgado
                FROM usuarios u
                LEFT JOIN juzgados j ON u.id_juzgado = j.id_juzgado
                WHERE u.correo = ? OR u.clave_empleado = ?
                LIMIT 1
                """;

        try (Connection conn = ConexionMySQL.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            String usuario = identificador.trim();
            ps.setString(1, usuario);
            ps.setString(2, usuario);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    JsonResponseUtil.sendMessage(
                            resp, HttpServletResponse.SC_UNAUTHORIZED, false,
                            "Credenciales inválidas.");
                    return;
                }

                int idUsuario = rs.getInt("id_usuario");
                Timestamp bloqueadoHasta = rs.getTimestamp("bloqueado_hasta");
                int intentos = rs.getInt("intentos_fallidos");

                if (!rs.getBoolean("activo")) {
                    JsonResponseUtil.sendMessage(
                            resp, HttpServletResponse.SC_FORBIDDEN, false,
                            "Su cuenta se encuentra desactivada.");
                    return;
                }

                if (bloqueadoHasta != null
                        && bloqueadoHasta.getTime() > System.currentTimeMillis()) {
                    enviarAccesoBloqueado(resp, bloqueadoHasta);
                    return;
                }

                String hash = rs.getString("password");
                boolean passwordValido =
                        hash != null && hash.startsWith("$2") && BCrypt.checkpw(password, hash);

                if (!passwordValido) {
                    int nuevosIntentos = (bloqueadoHasta == null ? intentos : 0) + 1;
                    Timestamp nuevoBloqueo = nuevosIntentos >= MAX_INTENTOS
                            ? new Timestamp(System.currentTimeMillis() + DURACION_BLOQUEO_MS)
                            : null;

                    String sqlIntento = """
                            UPDATE usuarios
                            SET intentos_fallidos = ?, bloqueado_hasta = ?
                            WHERE id_usuario = ?
                            """;

                    try (PreparedStatement psFail = conn.prepareStatement(sqlIntento)) {
                        psFail.setInt(1, nuevosIntentos);
                        psFail.setTimestamp(2, nuevoBloqueo);
                        psFail.setInt(3, idUsuario);
                        psFail.executeUpdate();
                    }

                    if (nuevoBloqueo != null) {
                        enviarAccesoBloqueado(resp, nuevoBloqueo);
                    } else {
                        JsonResponseUtil.sendMessage(
                                resp, HttpServletResponse.SC_UNAUTHORIZED, false,
                                "Contraseña incorrecta. Intento " + nuevosIntentos
                                        + " de " + MAX_INTENTOS + ".");
                    }
                    return;
                }

                try (PreparedStatement psReset = conn.prepareStatement(
                        "UPDATE usuarios SET intentos_fallidos = 0, bloqueado_hasta = NULL WHERE id_usuario = ?")) {
                    psReset.setInt(1, idUsuario);
                    psReset.executeUpdate();
                }

                String rol = rs.getString("rol");
                String claveEmpleado = rs.getString("clave_empleado");
                String nombreCompleto = rs.getString("nombre_completo");
                String nombreJuzgado = rs.getString("nombre_juzgado");

                HttpSession session = req.getSession(true);
                session.setAttribute("idUsuario", idUsuario);
                session.setAttribute("claveEmpleado", claveEmpleado);
                session.setAttribute("nombreCompleto", nombreCompleto);
                session.setAttribute("correo", rs.getString("correo"));
                session.setAttribute("rol", rol);
                session.setAttribute("idJuzgado", rs.getObject("id_juzgado"));
                session.setAttribute("nombreJuzgado", nombreJuzgado);

                String redirect = "SUPER_ADMIN".equals(rol)
                        ? "views/admin/index.html"
                        : resolveModuleViewPath(rol);

                Map<String, Object> resultado = new HashMap<>();
                resultado.put("ok", true);
                resultado.put("rol", rol);
                resultado.put("claveEmpleado", claveEmpleado);
                resultado.put("nombreCompleto", nombreCompleto);
                resultado.put("nombreJuzgado", nombreJuzgado);
                resultado.put("redirect", redirect);

                JsonResponseUtil.sendJson(resp, HttpServletResponse.SC_OK, resultado);
            }
        } catch (Exception error) {
            log("Error al procesar el inicio de sesión.", error);
            JsonResponseUtil.sendMessage(
                    resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, false,
                    "No se pudo iniciar sesión por un error del servidor.");
        }
    }

    private void enviarAccesoBloqueado(HttpServletResponse resp, Timestamp vencimiento)
            throws IOException {
        JsonResponseUtil.sendJson(resp, HttpServletResponse.SC_FORBIDDEN, Map.of(
                "ok", false,
                "codigo", "CUENTA_BLOQUEADA",
                "mensaje", "Cuenta bloqueada temporalmente por intentos fallidos.",
                "bloqueadoHasta", vencimiento.getTime(),
                "horaServidor", System.currentTimeMillis()
        ));
    }
}