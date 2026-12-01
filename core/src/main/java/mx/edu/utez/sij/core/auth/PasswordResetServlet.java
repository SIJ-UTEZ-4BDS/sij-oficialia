
package mx.edu.utez.sij.core.auth;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.core.util.EmailService;
import mx.edu.utez.sij.core.util.JsonResponseUtil;

import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import java.util.Locale;

@WebServlet("/api/auth/reset-password")
public class PasswordResetServlet extends HttpServlet {

    private static final SecureRandom RANDOM =
            new SecureRandom();

    private static final String MENSAJE_SOLICITUD =
            "Si existe una cuenta activa con ese correo, "
                    + "recibirá un código de recuperación.";

    // =====================================================
    // RECIBIR SOLICITUD
    // =====================================================

    @Override
    protected void doPost(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        req.setCharacterEncoding("UTF-8");

        String step =
                valor(req.getParameter("step"));

        String correo =
                valor(req.getParameter("correo"))
                        .toLowerCase(Locale.ROOT);

        if (correo.isBlank()
                || !correo.matches(
                "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"
        )) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "Ingrese un correo institucional válido."
            );

            return;
        }

        try {

            if ("request".equalsIgnoreCase(step)) {

                solicitarCodigo(
                        correo,
                        resp
                );

            } else if ("confirm".equalsIgnoreCase(step)) {

                confirmarCodigo(
                        correo,
                        req.getParameter("codigo"),
                        req.getParameter("nuevaPassword"),
                        resp
                );

            } else {

                JsonResponseUtil.sendMessage(
                        resp,
                        HttpServletResponse.SC_BAD_REQUEST,
                        false,
                        "Operación de recuperación no válida."
                );
            }

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );

        } catch (Exception e) {

            log(
                    "Error en recuperación de contraseña.",
                    e
            );

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible completar la recuperación."
            );
        }
    }

    // =====================================================
    // SOLICITAR CODIGO DE RECUPERACION
    // =====================================================

    private void solicitarCodigo(
            String correo,
            HttpServletResponse resp
    ) throws Exception {

        String codigo = null;

        String claveEmpleado = null;

        try (Connection conn =
                     ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                Integer idUsuario =
                        obtenerUsuarioActivo(
                                conn,
                                correo
                        );

                if (idUsuario != null) {

                    boolean solicitudReciente =
                            existeSolicitudReciente(
                                    conn,
                                    idUsuario
                            );

                    boolean limiteAlcanzado =
                            limiteSolicitudesAlcanzado(
                                    conn,
                                    idUsuario
                            );

                    if (!solicitudReciente
                            && !limiteAlcanzado) {

                        invalidarCodigos(
                                conn,
                                idUsuario
                        );

                        codigo = generarCodigo();

                        String codigoHash =
                                BCrypt.hashpw(
                                        codigo,
                                        BCrypt.gensalt(12)
                                );

                        claveEmpleado =
                                consultarClaveEmpleado(
                                        conn,
                                        idUsuario
                                );

                        guardarCodigo(
                                conn,
                                idUsuario,
                                codigoHash
                        );
                    }
                }

                conn.commit();

            } catch (SQLException | RuntimeException e) {

                conn.rollback();

                throw e;
            }
        }

        if (codigo != null) {

            try {

                EmailService.sendRecoveryCode(
                        correo,
                        claveEmpleado,
                        codigo
                );

            } catch (Exception e) {

                log(
                        "No se pudo enviar el correo de recuperación.",
                        e
                );
            }
        }

        // La respuesta es igual aunque el correo
        // no pertenezca a una cuenta registrada.

        JsonResponseUtil.sendMessage(
                resp,
                HttpServletResponse.SC_OK,
                true,
                MENSAJE_SOLICITUD
        );
    }

    // =====================================================
    // OBTENER USUARIO ACTIVO
    // =====================================================

    private Integer obtenerUsuarioActivo(
            Connection conn,
            String correo
    ) throws SQLException {

        String sql = """
                SELECT ID_USUARIO
                FROM USUARIOS
                WHERE LOWER(CORREO) = ?
                  AND ACTIVO = 1
                FOR UPDATE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, correo);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    return null;
                }

                return rs.getInt("ID_USUARIO");
            }
        }
    }

    // =====================================================
    // CONSULTAR CLAVE DE EMPLEADO
    // =====================================================

    private String consultarClaveEmpleado(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                SELECT CLAVE_EMPLEADO
                FROM USUARIOS
                WHERE ID_USUARIO = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {

                    return valor(
                            rs.getString("CLAVE_EMPLEADO")
                    );
                }

                return "";
            }
        }
    }

    // =====================================================
    // GENERAR CODIGO SEGURO DE SEIS DIGITOS
    // =====================================================

    private String generarCodigo() {

        int numero = RANDOM.nextInt(1_000_000);

        return String.format(
                Locale.ROOT,
                "%06d",
                numero
        );
    }

    // =====================================================
    // EVITAR SOLICITUDES CONSECUTIVAS
    // =====================================================

    private boolean existeSolicitudReciente(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                SELECT COUNT(*)
                FROM RECUPERACION_PASSWORD
                WHERE ID_USUARIO = ?
                  AND FECHA_SOLICITUD >
                      CURRENT_TIMESTAMP
                      - INTERVAL '1' MINUTE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            try (ResultSet rs = ps.executeQuery()) {

                return rs.next()
                        && rs.getInt(1) > 0;
            }
        }
    }

    private boolean limiteSolicitudesAlcanzado(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                SELECT COUNT(*)
                FROM RECUPERACION_PASSWORD
                WHERE ID_USUARIO = ?
                  AND FECHA_SOLICITUD >
                      CURRENT_TIMESTAMP
                      - INTERVAL '1' HOUR
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            try (ResultSet rs = ps.executeQuery()) {

                return rs.next()
                        && rs.getInt(1) >= 5;
            }
        }
    }

    // =====================================================
    // GUARDAR CODIGO EN ORACLE
    // =====================================================

    private void guardarCodigo(
            Connection conn,
            int idUsuario,
            String codigoHash
    ) throws SQLException {

        String sql = """
                INSERT INTO RECUPERACION_PASSWORD (
                    ID_USUARIO,
                    TOKEN_HASH,
                    FECHA_SOLICITUD,
                    FECHA_EXPIRACION,
                    UTILIZADO
                )
                VALUES (
                    ?,
                    ?,
                    CURRENT_TIMESTAMP,
                    CURRENT_TIMESTAMP
                        + INTERVAL '15' MINUTE,
                    0
                )
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);
            ps.setString(2, codigoHash);

            if (ps.executeUpdate() != 1) {

                throw new SQLException(
                        "No se pudo guardar el código de recuperación."
                );
            }
        }
    }

    // =====================================================
    // CONFIRMAR CODIGO Y CAMBIAR CONTRASENA
    // =====================================================

    private void confirmarCodigo(
            String correo,
            String codigoRecibido,
            String nuevaPassword,
            HttpServletResponse resp
    ) throws SQLException, IOException {

        String codigo = valor(codigoRecibido);

        if (!codigo.matches("\\d{6}")) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "Ingrese un código válido de seis dígitos."
            );

            return;
        }

        validarPassword(nuevaPassword);

        boolean actualizado = false;

        try (Connection conn =
                     ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                Integer idUsuario =
                        obtenerUsuarioActivo(
                                conn,
                                correo
                        );

                if (idUsuario != null) {

                    CodigoRecuperacion recuperacion =
                            consultarCodigoVigente(
                                    conn,
                                    idUsuario
                            );

                    if (recuperacion != null) {

                        boolean codigoCorrecto =
                                verificarCodigo(
                                        codigo,
                                        recuperacion.hash()
                                );

                        // El código se consume después
                        // de un intento de confirmación.
                        // Si es incorrecto, se debe solicitar otro.

                        consumirCodigo(
                                conn,
                                recuperacion.id()
                        );

                        if (codigoCorrecto) {

                            String passwordHash =
                                    BCrypt.hashpw(
                                            nuevaPassword,
                                            BCrypt.gensalt(12)
                                    );

                            actualizarPassword(
                                    conn,
                                    idUsuario,
                                    passwordHash
                            );

                            invalidarCodigos(
                                    conn,
                                    idUsuario
                            );

                            registrarAuditoria(
                                    conn,
                                    idUsuario
                            );

                            actualizado = true;
                        }
                    }
                }

                conn.commit();

            } catch (SQLException | RuntimeException e) {

                conn.rollback();

                throw e;
            }
        }

        if (!actualizado) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "El código es inválido, ya fue utilizado "
                            + "o ha expirado. Solicite uno nuevo."
            );

            return;
        }

        JsonResponseUtil.sendMessage(
                resp,
                HttpServletResponse.SC_OK,
                true,
                "Contraseña actualizada y cuenta "
                        + "desbloqueada con éxito."
        );
    }

    // =====================================================
    // CONSULTAR CODIGO VIGENTE
    // =====================================================

    private CodigoRecuperacion consultarCodigoVigente(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                SELECT ID_RECUPERACION,
                       TOKEN_HASH
                FROM RECUPERACION_PASSWORD
                WHERE ID_USUARIO = ?
                  AND NVL(UTILIZADO, 0) = 0
                  AND FECHA_EXPIRACION >
                      CURRENT_TIMESTAMP
                ORDER BY FECHA_SOLICITUD DESC,
                         ID_RECUPERACION DESC
                FETCH FIRST 1 ROWS ONLY
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    return null;
                }

                return new CodigoRecuperacion(
                        rs.getLong("ID_RECUPERACION"),
                        rs.getString("TOKEN_HASH")
                );
            }
        }
    }

    private boolean verificarCodigo(
            String codigo,
            String hash
    ) {

        if (hash == null || hash.isBlank()) {

            return false;
        }

        try {

            return BCrypt.checkpw(
                    codigo,
                    hash
            );

        } catch (IllegalArgumentException e) {

            return false;
        }
    }

    // =====================================================
    // MARCAR CODIGO COMO UTILIZADO
    // =====================================================

    private void consumirCodigo(
            Connection conn,
            long idRecuperacion
    ) throws SQLException {

        String sql = """
                UPDATE RECUPERACION_PASSWORD
                SET UTILIZADO = 1,
                    FECHA_UTILIZACION =
                        CURRENT_TIMESTAMP
                WHERE ID_RECUPERACION = ?
                  AND NVL(UTILIZADO, 0) = 0
                  AND FECHA_EXPIRACION >
                      CURRENT_TIMESTAMP
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setLong(1, idRecuperacion);

            if (ps.executeUpdate() != 1) {

                throw new IllegalArgumentException(
                        "El código ya fue utilizado o ha expirado."
                );
            }
        }
    }

    // =====================================================
    // INVALIDAR CODIGOS ANTERIORES
    // =====================================================

    private void invalidarCodigos(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                UPDATE RECUPERACION_PASSWORD
                SET UTILIZADO = 1,
                    FECHA_UTILIZACION =
                        CURRENT_TIMESTAMP
                WHERE ID_USUARIO = ?
                  AND NVL(UTILIZADO, 0) = 0
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            ps.executeUpdate();
        }
    }

    // =====================================================
    // ACTUALIZAR CONTRASENA Y DESBLOQUEAR CUENTA
    // =====================================================

    private void actualizarPassword(
            Connection conn,
            int idUsuario,
            String passwordHash
    ) throws SQLException {

        String sql = """
                UPDATE USUARIOS
                SET CONTRASENA_HASH = ?,
                    INTENTOS_FALLIDOS = 0,
                    BLOQUEADO_HASTA = NULL
                WHERE ID_USUARIO = ?
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, passwordHash);
            ps.setInt(2, idUsuario);

            if (ps.executeUpdate() != 1) {

                throw new SQLException(
                        "No se pudo actualizar la contraseña."
                );
            }
        }
    }

    // =====================================================
    // REGISTRAR AUDITORIA
    // =====================================================

    private void registrarAuditoria(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                INSERT INTO AUDITORIA (
                    ID_USUARIO,
                    MODULO,
                    ENTIDAD,
                    ID_REGISTRO_AFECTADO,
                    ACCION,
                    FECHA_EVENTO,
                    DETALLE
                )
                VALUES (
                    ?,
                    'AUTENTICACION',
                    'USUARIOS',
                    ?,
                    'RECUPERACION_PASSWORD',
                    CURRENT_TIMESTAMP,
                    ?
                )
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            ps.setString(
                    2,
                    String.valueOf(idUsuario)
            );

            ps.setString(
                    3,
                    "Contraseña restablecida mediante "
                            + "correo institucional."
            );

            if (ps.executeUpdate() != 1) {

                throw new SQLException(
                        "No se pudo registrar la auditoría."
                );
            }
        }
    }

    // =====================================================
    // VALIDAR NUEVA CONTRASENA
    // =====================================================

    private void validarPassword(
            String password
    ) {

        if (password == null
                || password.isBlank()
                || password.length() < 8) {

            throw new IllegalArgumentException(
                    "La contraseña debe contener "
                            + "al menos ocho caracteres."
            );
        }

        if (password.getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {

            throw new IllegalArgumentException(
                    "La contraseña supera la longitud permitida."
            );
        }
    }

    private String valor(String texto) {

        return texto == null
                ? ""
                : texto.trim();
    }

    private record CodigoRecuperacion(
            long id,
            String hash
    ) {
    }
}
