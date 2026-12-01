
package mx.edu.utez.sij.core.auth;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.core.util.JsonResponseUtil;

import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;

@WebServlet(urlPatterns = {
        "/api/auth/login",
        "/api/auth/session"
})
public class LoginServlet extends HttpServlet {

    private static final int MAX_INTENTOS = 3;

    private static final long DURACION_BLOQUEO_MS =
            30L * 60 * 1000;

    public static String resolveModuleViewPath(String rol) {

        if (rol == null) {
            return "views/dashboard/index.html";
        }

        if (rol.contains("OFICIALIA")) {
            return "views/oficialia/panel.html";
        }

        if (rol.contains("AUDIENCIA")
                || rol.contains("SALA")) {
            return "views/audiencias/index.html";
        }

        if (rol.contains("PERITO")) {
            return "views/peritos/index.html";
        }

        if (rol.contains("TOCA")
                || rol.contains("MAGISTRADO")) {
            return "views/tocas/index.html";
        }

        return "views/dashboard/index.html";
    }

    @Override
    protected void doGet(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        HttpSession session = req.getSession(false);

        if (session == null
                || session.getAttribute("idUsuario") == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "Sesión no activa"
            );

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

        data.put(
                "rutaModulo",
                "../../" + resolveModuleViewPath(rol)
        );

        JsonResponseUtil.sendJson(
                resp,
                HttpServletResponse.SC_OK,
                data
        );
    }

    @Override
    protected void doPost(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        req.setCharacterEncoding("UTF-8");

        String identificador = req.getParameter("usuario");
        String password = req.getParameter("password");

        if (identificador == null
                || password == null
                || identificador.isBlank()
                || password.isBlank()) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "Ingrese su clave/correo y contraseña."
            );

            return;
        }

        String sql = """
                SELECT
                    u.ID_USUARIO,
                    u.CLAVE_EMPLEADO,
                    u.NOMBRE_COMPLETO,
                    u.CORREO,
                    u.CONTRASENA_HASH AS PASSWORD,
                    r.NOMBRE AS ROL,
                    u.ID_JUZGADO,
                    NVL(u.INTENTOS_FALLIDOS, 0)
                        AS INTENTOS_FALLIDOS,
                    u.BLOQUEADO_HASTA,
                    u.ACTIVO,
                    CASE
                        WHEN j.ID_JUZGADO IS NULL
                            THEN 'Consejo de la Judicatura (Global)'
                        WHEN j.NUMERO_JUZGADO IS NULL
                            THEN j.NOMBRE
                        ELSE j.NUMERO_JUZGADO || ' - ' || j.NOMBRE
                    END AS NOMBRE_JUZGADO
                FROM USUARIOS u
                INNER JOIN ROLES r
                    ON u.ID_ROL = r.ID_ROL
                LEFT JOIN JUZGADOS j
                    ON u.ID_JUZGADO = j.ID_JUZGADO
                WHERE LOWER(u.CORREO) = LOWER(?)
                   OR u.CLAVE_EMPLEADO = ?
                FETCH FIRST 1 ROWS ONLY
                """;

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try (PreparedStatement ps =
                         conn.prepareStatement(sql)) {

                String usuario = identificador.trim();

                ps.setString(1, usuario);
                ps.setString(2, usuario);

                try (ResultSet rs = ps.executeQuery()) {

                    if (!rs.next()) {

                        conn.rollback();

                        JsonResponseUtil.sendMessage(
                                resp,
                                HttpServletResponse.SC_UNAUTHORIZED,
                                false,
                                "Credenciales inválidas."
                        );

                        return;
                    }

                    int idUsuario = rs.getInt("ID_USUARIO");

                    String hash = rs.getString("PASSWORD");
                    String rol = rs.getString("ROL");

                    String claveEmpleado =
                            rs.getString("CLAVE_EMPLEADO");

                    String nombreCompleto =
                            rs.getString("NOMBRE_COMPLETO");

                    String correo = rs.getString("CORREO");

                    String nombreJuzgado =
                            rs.getString("NOMBRE_JUZGADO");

                    int juzgado = rs.getInt("ID_JUZGADO");

                    Integer idJuzgado =
                            rs.wasNull() ? null : juzgado;

                    // Bloquear la fila para evitar que intentos
                    // simultáneos alteren el contador.

                    String sqlBloqueo = """
                            SELECT ACTIVO,
                                   NVL(INTENTOS_FALLIDOS, 0)
                                       AS INTENTOS_FALLIDOS,
                                   BLOQUEADO_HASTA,
                                   CONTRASENA_HASH
                            FROM USUARIOS
                            WHERE ID_USUARIO = ?
                            FOR UPDATE
                            """;

                    boolean activo;
                    int intentos;
                    Timestamp bloqueadoHasta;

                    try (PreparedStatement psBloqueo =
                                 conn.prepareStatement(sqlBloqueo)) {

                        psBloqueo.setInt(1, idUsuario);

                        try (ResultSet cuenta =
                                     psBloqueo.executeQuery()) {

                            if (!cuenta.next()) {

                                conn.rollback();

                                JsonResponseUtil.sendMessage(
                                        resp,
                                        HttpServletResponse.SC_UNAUTHORIZED,
                                        false,
                                        "Credenciales inválidas."
                                );

                                return;
                            }

                            activo = cuenta.getInt("ACTIVO") == 1;

                            intentos = cuenta.getInt(
                                    "INTENTOS_FALLIDOS"
                            );

                            bloqueadoHasta = cuenta.getTimestamp(
                                    "BLOQUEADO_HASTA"
                            );

                            hash = cuenta.getString(
                                    "CONTRASENA_HASH"
                            );
                        }
                    }

                    if (!activo) {

                        conn.rollback();

                        JsonResponseUtil.sendMessage(
                                resp,
                                HttpServletResponse.SC_FORBIDDEN,
                                false,
                                "Su cuenta se encuentra desactivada."
                        );

                        return;
                    }

                    if (bloqueadoHasta != null
                            && bloqueadoHasta.getTime()
                            > System.currentTimeMillis()) {

                        conn.rollback();

                        enviarAccesoBloqueado(
                                resp,
                                bloqueadoHasta
                        );

                        return;
                    }

                    boolean passwordValido = false;

                    try {

                        if (hash != null && hash.startsWith("$2")) {

                            passwordValido =
                                    BCrypt.checkpw(password, hash);
                        }

                    } catch (IllegalArgumentException ignored) {

                        passwordValido = false;
                    }

                    if (!passwordValido) {

                        int nuevosIntentos =
                                (bloqueadoHasta == null
                                        ? intentos
                                        : 0) + 1;

                        Timestamp nuevoBloqueo =
                                nuevosIntentos >= MAX_INTENTOS
                                        ? new Timestamp(
                                        System.currentTimeMillis()
                                        + DURACION_BLOQUEO_MS)
                                        : null;

                        String sqlIntento = """
                                UPDATE USUARIOS
                                SET INTENTOS_FALLIDOS = ?,
                                    BLOQUEADO_HASTA = ?
                                WHERE ID_USUARIO = ?
                                """;

                        try (PreparedStatement psFail =
                                     conn.prepareStatement(sqlIntento)) {

                            psFail.setInt(1, nuevosIntentos);

                            psFail.setTimestamp(2, nuevoBloqueo);

                            psFail.setInt(3, idUsuario);

                            psFail.executeUpdate();
                        }

                        conn.commit();

                        if (nuevoBloqueo != null) {

                            enviarAccesoBloqueado(
                                    resp,
                                    nuevoBloqueo
                            );

                        } else {

                            JsonResponseUtil.sendMessage(
                                    resp,
                                    HttpServletResponse.SC_UNAUTHORIZED,
                                    false,
                                    "Contraseña incorrecta. Intento "
                                            + nuevosIntentos
                                            + " de "
                                            + MAX_INTENTOS
                                            + "."
                            );
                        }

                        return;
                    }

                    String sqlReset = """
                            UPDATE USUARIOS
                            SET INTENTOS_FALLIDOS = 0,
                                BLOQUEADO_HASTA = NULL,
                                ULTIMO_ACCESO = CURRENT_TIMESTAMP
                            WHERE ID_USUARIO = ?
                            """;

                    try (PreparedStatement psReset =
                                 conn.prepareStatement(sqlReset)) {

                        psReset.setInt(1, idUsuario);

                        psReset.executeUpdate();
                    }

                    conn.commit();

                    HttpSession anterior =
                            req.getSession(false);

                    if (anterior != null) {
                        anterior.invalidate();
                    }

                    HttpSession session = req.getSession(true);

                    session.setAttribute("idUsuario", idUsuario);
                    session.setAttribute("claveEmpleado", claveEmpleado);
                    session.setAttribute("nombreCompleto", nombreCompleto);
                    session.setAttribute("correo", correo);
                    session.setAttribute("rol", rol);
                    session.setAttribute("idJuzgado", idJuzgado);
                    session.setAttribute("nombreJuzgado", nombreJuzgado);

                    session.setMaxInactiveInterval(30 * 60);

                    String redirect =
                            "SUPER_ADMIN".equals(rol)
                                    ? "views/admin/index.html"
                                    : resolveModuleViewPath(rol);

                    Map<String, Object> resultado =
                            new HashMap<>();

                    resultado.put("ok", true);
                    resultado.put("rol", rol);
                    resultado.put("claveEmpleado", claveEmpleado);
                    resultado.put("nombreCompleto", nombreCompleto);
                    resultado.put("nombreJuzgado", nombreJuzgado);
                    resultado.put("redirect", redirect);

                    JsonResponseUtil.sendJson(
                            resp,
                            HttpServletResponse.SC_OK,
                            resultado
                    );
                }

            } catch (Exception error) {

                conn.rollback();

                throw error;
            }

        } catch (Exception error) {

            log(
                    "Error al procesar el inicio de sesión en Oracle.",
                    error
            );

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No se pudo iniciar sesión por un error del servidor."
            );
        }
    }

    private void enviarAccesoBloqueado(
            HttpServletResponse resp,
            Timestamp vencimiento
    ) throws IOException {

        JsonResponseUtil.sendJson(
                resp,
                HttpServletResponse.SC_FORBIDDEN,
                Map.of(
                        "ok", false,
                        "codigo", "CUENTA_BLOQUEADA",
                        "mensaje",
                        "Cuenta bloqueada temporalmente por intentos fallidos.",
                        "bloqueadoHasta",
                        vencimiento.getTime(),
                        "horaServidor",
                        System.currentTimeMillis()
                )
        );
    }
}
