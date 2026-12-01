
package mx.edu.utez.sij.controller.admin;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import mx.edu.utez.sij.core.auth.LoginServlet;
import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.core.util.EmployeeCodeUtil;
import mx.edu.utez.sij.core.util.JsonResponseUtil;

import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

@WebServlet("/api/admin/users")
public class UserAdminServlet extends HttpServlet {

    // =====================================================
    // ROLES PERMITIDOS
    // =====================================================

    private List<Map<String, String>> getAllowedTargetRoles(
            String callerRole
    ) {

        if (callerRole == null) {
            return Collections.emptyList();
        }

        return switch (callerRole) {

            case "SUPER_ADMIN" -> List.of(
                    Map.of(
                            "codigo", "ADMIN_OFICIALIA",
                            "etiqueta", "Administrador de Oficialía de Partes",
                            "modulo", "OFICIALIA"
                    ),
                    Map.of(
                            "codigo", "ADMIN_AUDIENCIAS",
                            "etiqueta", "Administrador de Gestión de Audiencias",
                            "modulo", "AUDIENCIAS"
                    ),
                    Map.of(
                            "codigo", "ADMIN_TOCAS",
                            "etiqueta", "Administrador de Segunda Instancia",
                            "modulo", "TOCAS"
                    ),
                    Map.of(
                            "codigo", "ADMIN_PERITOS",
                            "etiqueta", "Coordinador de Peritos",
                            "modulo", "PERITOS"
                    )
            );

            case "ADMIN_OFICIALIA" -> List.of(
                    Map.of(
                            "codigo", "OPERADOR_OFICIALIA",
                            "etiqueta", "Capturista de Oficialía de Partes",
                            "modulo", "OFICIALIA"
                    ),
                    Map.of(
                            "codigo", "SECRETARIO_OFICIALIA",
                            "etiqueta", "Oficial Turnador",
                            "modulo", "OFICIALIA"
                    )
            );

            case "ADMIN_AUDIENCIAS" -> List.of(
                    Map.of(
                            "codigo", "JUEZ_AUDIENCIA",
                            "etiqueta", "Juez de Audiencia Oral",
                            "modulo", "AUDIENCIAS"
                    ),
                    Map.of(
                            "codigo", "ENCARGADO_SALA",
                            "etiqueta", "Abogado / Encargado de Audiencia",
                            "modulo", "AUDIENCIAS"
                    )
            );

            case "ADMIN_TOCAS" -> List.of(
                    Map.of(
                            "codigo", "MAGISTRADO_TOCAS",
                            "etiqueta", "Magistrado de Sala",
                            "modulo", "TOCAS"
                    )
            );

            case "ADMIN_PERITOS" -> List.of(
                    Map.of(
                            "codigo", "PERITO_JUDICIAL",
                            "etiqueta", "Perito Judicial",
                            "modulo", "PERITOS"
                    )
            );

            default -> Collections.emptyList();
        };
    }

    private String resolveModuloFromRole(String rol) {

        if (rol == null) return "GLOBAL";

        if (rol.contains("OFICIALIA")) {
            return "OFICIALIA";
        }

        if (rol.contains("AUDIENCIA")
                || rol.contains("SALA")) {

            return "AUDIENCIAS";
        }

        if (rol.contains("TOCA")
                || rol.contains("MAGISTRADO")) {

            return "TOCAS";
        }

        if (rol.contains("PERITO")) {

            return "PERITOS";
        }

        return "GLOBAL";
    }

    private boolean isRoleAllowedForCaller(
            String callerRole,
            String targetRole
    ) {

        return getAllowedTargetRoles(callerRole)
                .stream()
                .anyMatch(
                        rol -> rol.get("codigo")
                                .equals(targetRole)
                );
    }

    private boolean esSuperAdmin(String rol) {

        return "SUPER_ADMIN".equals(rol);
    }

    private Integer obtenerEnteroSesion(
            HttpSession session,
            String atributo
    ) {

        Object dato = session.getAttribute(atributo);

        if (dato instanceof Number numero) {

            int resultado = numero.intValue();

            return resultado > 0 ? resultado : null;
        }

        if (dato instanceof String texto) {

            try {

                int resultado = Integer.parseInt(texto);

                return resultado > 0 ? resultado : null;

            } catch (NumberFormatException ignored) {
            }
        }

        return null;
    }

    // =====================================================
    // COMPROBAR COLUMNA CURP
    // =====================================================

    private boolean existeColumnaCurp(
            Connection conn
    ) throws SQLException {

        String sql = """
                SELECT COUNT(*)
                FROM USER_TAB_COLUMNS
                WHERE TABLE_NAME = 'USUARIOS'
                  AND COLUMN_NAME = 'CURP'
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql);

             ResultSet rs = ps.executeQuery()) {

            return rs.next() && rs.getInt(1) > 0;
        }
    }

    // =====================================================
    // VALIDAR ADMINISTRADOR ACTIVO
    // =====================================================

    private void validarAdministrador(
            Connection conn,
            int idUsuario,
            String rol,
            Integer idJuzgado
    ) throws SQLException {

        String sql = """
                SELECT u.ACTIVO,
                       u.ID_JUZGADO,
                       r.NOMBRE AS ROL
                FROM USUARIOS u
                INNER JOIN ROLES r
                    ON r.ID_ROL = u.ID_ROL
                WHERE u.ID_USUARIO = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()
                        || rs.getInt("ACTIVO") != 1
                        || !rol.equals(rs.getString("ROL"))) {

                    throw new SecurityException(
                            "Su cuenta ya no tiene permisos administrativos."
                    );
                }

                int juzgado = rs.getInt("ID_JUZGADO");

                Integer juzgadoActual =
                        rs.wasNull() ? null : juzgado;

                if (!esSuperAdmin(rol)
                        && !Objects.equals(
                        idJuzgado,
                        juzgadoActual
                )) {

                    throw new SecurityException(
                            "La adscripción de su cuenta cambió."
                    );
                }
            }
        }
    }

    // =====================================================
    // CONSULTAR USUARIOS
    // =====================================================

    @Override
    protected void doGet(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        HttpSession session = req.getSession(false);

        if (session == null
                || session.getAttribute("rol") == null
                || obtenerEnteroSesion(
                session, "idUsuario"
        ) == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "No autenticado."
            );

            return;
        }

        String callerRole =
                session.getAttribute("rol").toString();

        Integer callerJuzgado =
                obtenerEnteroSesion(
                        session,
                        "idJuzgado"
                );

        int callerId =
                obtenerEnteroSesion(
                        session,
                        "idUsuario"
                );

        List<Map<String, String>> allowedRoles =
                getAllowedTargetRoles(callerRole);

        if (allowedRoles.isEmpty()) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Sin permisos administrativos."
            );

            return;
        }

        if (!esSuperAdmin(callerRole)
                && callerJuzgado == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Su cuenta no tiene un juzgado asignado."
            );

            return;
        }

        String accion = req.getParameter("accion");

        try (Connection conn = ConexionOracle.getConnection()) {

            validarAdministrador(
                    conn,
                    callerId,
                    callerRole,
                    callerJuzgado
            );

            boolean curpDisponible =
                    existeColumnaCurp(conn);

            if ("validarDuplicado".equals(accion)) {

                validarDuplicado(
                        req,
                        resp,
                        conn,
                        curpDisponible,
                        callerRole,
                        callerJuzgado
                );

                return;
            }

            List<String> roleCodes =
                    allowedRoles.stream()
                            .map(r -> r.get("codigo"))
                            .toList();

            String placeholders =
                    String.join(
                            ",",
                            Collections.nCopies(
                                    roleCodes.size(),
                                    "?"
                            )
                    );

            String columnaCurp =
                    curpDisponible
                            ? "u.CURP"
                            : "CAST(NULL AS VARCHAR2(18))";

            StringBuilder sql = new StringBuilder(
                    """
                    SELECT
                        u.ID_USUARIO,
                        u.CLAVE_EMPLEADO,
                        u.NOMBRE_COMPLETO,
                        u.CORREO,
                        u.TELEFONO_CONTACTO,
                    """
            );

            sql.append(columnaCurp)
                    .append(" AS CURP, ");

            sql.append("""
                    u.CARGO_ESPECIFICO,
                    u.MODULO_ADSCRIPCION,
                    r.NOMBRE AS ROL,
                    u.ID_JUZGADO,
                    u.ACTIVO,
                    NVL(u.INTENTOS_FALLIDOS, 0)
                        AS INTENTOS_FALLIDOS,
                    CASE
                        WHEN u.BLOQUEADO_HASTA > CURRENT_TIMESTAMP
                        THEN 1
                        ELSE 0
                    END AS BLOQUEADO,
                    u.FECHA_CREACION,
                    CASE
                        WHEN j.ID_JUZGADO IS NULL
                            THEN 'Sin Adscripción'
                        WHEN j.NUMERO_JUZGADO IS NULL
                            THEN j.NOMBRE
                        ELSE j.NUMERO_JUZGADO
                            || ' - ' || j.NOMBRE
                    END AS NOMBRE_JUZGADO,
                    d.NOMBRE AS NOMBRE_DISTRITO
                FROM USUARIOS u
                INNER JOIN ROLES r
                    ON r.ID_ROL = u.ID_ROL
                LEFT JOIN JUZGADOS j
                    ON j.ID_JUZGADO = u.ID_JUZGADO
                LEFT JOIN DISTRITOS d
                    ON d.ID_DISTRITO = j.ID_DISTRITO
                WHERE r.NOMBRE IN (
                """);

            sql.append(placeholders).append(") ");

            if (!esSuperAdmin(callerRole)) {

                sql.append("AND u.ID_JUZGADO = ? ");
            }

            sql.append(
                    "ORDER BY u.ACTIVO DESC, u.ID_USUARIO DESC"
            );

            List<Map<String, Object>> usuarios =
                    new ArrayList<>();

            try (PreparedStatement ps =
                         conn.prepareStatement(sql.toString())) {

                int indice = 1;

                for (String codigo : roleCodes) {

                    ps.setString(indice++, codigo);
                }

                if (!esSuperAdmin(callerRole)) {

                    ps.setInt(
                            indice,
                            callerJuzgado
                    );
                }

                try (ResultSet rs = ps.executeQuery()) {

                    while (rs.next()) {

                        Map<String, Object> usuario =
                                new HashMap<>();

                        String rolUsuario =
                                rs.getString("ROL");

                        String distrito =
                                valor(
                                        rs.getString(
                                                "NOMBRE_DISTRITO"
                                        )
                                );

                        String juzgado =
                                valor(
                                        rs.getString(
                                                "NOMBRE_JUZGADO"
                                        )
                                );

                        usuario.put(
                                "idUsuario",
                                rs.getInt("ID_USUARIO")
                        );

                        usuario.put(
                                "claveEmpleado",
                                valor(rs.getString("CLAVE_EMPLEADO"))
                        );

                        usuario.put(
                                "nombreCompleto",
                                valor(rs.getString("NOMBRE_COMPLETO"))
                        );

                        usuario.put(
                                "correo",
                                valor(rs.getString("CORREO"))
                        );

                        usuario.put(
                                "telefono",
                                valor(rs.getString("TELEFONO_CONTACTO"))
                        );

                        usuario.put(
                                "curp",
                                valor(rs.getString("CURP"))
                        );

                        usuario.put(
                                "cargo",
                                valor(rs.getString("CARGO_ESPECIFICO"))
                        );

                        usuario.put(
                                "modulo",
                                resolveModuloFromRole(rolUsuario)
                        );

                        usuario.put(
                                "rol",
                                rolUsuario
                        );

                        int idJuzgado =
                                rs.getInt("ID_JUZGADO");

                        usuario.put(
                                "idJuzgado",
                                rs.wasNull()
                                        ? null
                                        : idJuzgado
                        );

                        usuario.put(
                                "juzgado",
                                juzgado
                                        + (distrito.isBlank()
                                        ? ""
                                        : " • " + distrito)
                        );

                        usuario.put(
                                "activo",
                                rs.getInt("ACTIVO") == 1
                        );

                        usuario.put(
                                "intentosFallidos",
                                rs.getInt("INTENTOS_FALLIDOS")
                        );

                        usuario.put(
                                "bloqueado",
                                rs.getInt("BLOQUEADO") == 1
                        );

                        Timestamp fecha =
                                rs.getTimestamp(
                                        "FECHA_CREACION"
                                );

                        usuario.put(
                                "fechaAlta",
                                fecha == null
                                        ? ""
                                        : fecha.toString()
                        );

                        usuarios.add(usuario);
                    }
                }
            }

            List<Map<String, Object>> juzgados =
                    consultarJuzgados(
                            conn,
                            callerRole,
                            callerJuzgado
                    );

            List<Map<String, String>> rolesDisponibles =
                    consultarRolesDisponibles(
                            conn,
                            allowedRoles
                    );

            Map<String, Object> response =
                    new HashMap<>();

            response.put("ok", true);
            response.put("miRol", callerRole);

            response.put(
                    "miNombre",
                    session.getAttribute("nombreCompleto")
            );

            response.put(
                    "miClave",
                    session.getAttribute("claveEmpleado")
            );

            response.put(
                    "miJuzgado",
                    session.getAttribute("nombreJuzgado")
            );

            response.put(
                    "rutaModuloPropio",
                    "../../"
                            + LoginServlet.resolveModuleViewPath(
                            callerRole
                    )
            );

            response.put(
                    "esSuperAdmin",
                    esSuperAdmin(callerRole)
            );

            response.put(
                    "rolesPermitidos",
                    rolesDisponibles
            );

            response.put(
                    "juzgadosPermitidos",
                    juzgados
            );

            response.put(
                    "curpDisponible",
                    curpDisponible
            );

            response.put(
                    "usuarios",
                    usuarios
            );

            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_OK,
                    response
            );

        } catch (SecurityException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    e.getMessage()
            );

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );

        } catch (SQLException e) {

            log(
                    "Error al consultar usuarios en Oracle.",
                    e
            );

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible consultar el padrón de usuarios."
            );
        }
    }

    // =====================================================
    // CONSULTAR JUZGADOS PERMITIDOS
    // =====================================================

    private List<Map<String, Object>> consultarJuzgados(
            Connection conn,
            String callerRole,
            Integer callerJuzgado
    ) throws SQLException {

        List<Map<String, Object>> juzgados =
                new ArrayList<>();

        String sql = """
                SELECT j.ID_JUZGADO,
                       j.NUMERO_JUZGADO,
                       j.NOMBRE,
                       d.NOMBRE AS NOMBRE_DISTRITO
                FROM JUZGADOS j
                LEFT JOIN DISTRITOS d
                    ON d.ID_DISTRITO = j.ID_DISTRITO
                WHERE j.ACTIVO = 1
                """;

        if (!esSuperAdmin(callerRole)) {

            sql += " AND j.ID_JUZGADO = ?";
        }

        sql += " ORDER BY j.ID_DISTRITO, j.ID_JUZGADO";

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            if (!esSuperAdmin(callerRole)) {

                ps.setInt(
                        1,
                        callerJuzgado
                );
            }

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    String numero =
                            valor(rs.getString("NUMERO_JUZGADO"));

                    String nombre =
                            valor(rs.getString("NOMBRE"));

                    String distrito =
                            valor(rs.getString("NOMBRE_DISTRITO"));

                    String descripcion =
                            numero.isBlank()
                                    ? nombre
                                    : numero + " - " + nombre;

                    if (!distrito.isBlank()) {

                        descripcion += " (" + distrito + ")";
                    }

                    Map<String, Object> juzgado =
                            new HashMap<>();

                    juzgado.put(
                            "idJuzgado",
                            rs.getInt("ID_JUZGADO")
                    );

                    juzgado.put(
                            "descripcion",
                            descripcion
                    );

                    juzgados.add(juzgado);
                }
            }
        }

        return juzgados;
    }

    // =====================================================
    // CONSULTAR ROLES REALES DE ORACLE
    // =====================================================

    private List<Map<String, String>> consultarRolesDisponibles(
            Connection conn,
            List<Map<String, String>> permitidos
    ) throws SQLException {

        Set<String> existentes =
                new HashSet<>();

        String sql = """
                SELECT NOMBRE
                FROM ROLES
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql);

             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {

                existentes.add(
                        rs.getString("NOMBRE")
                );
            }
        }

        return permitidos.stream()
                .filter(
                        rol -> existentes.contains(
                                rol.get("codigo")
                        )
                )
                .toList();
    }

    private int obtenerIdRol(
            Connection conn,
            String rol
    ) throws SQLException {

        String sql = """
                SELECT ID_ROL
                FROM ROLES
                WHERE NOMBRE = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, rol);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El rol solicitado no existe en Oracle."
                    );
                }

                return rs.getInt("ID_ROL");
            }
        }
    }

    // =====================================================
    // VALIDACION DE DATOS DUPLICADOS
    // =====================================================

    private void validarDuplicado(
            HttpServletRequest req,
            HttpServletResponse resp,
            Connection conn,
            boolean curpDisponible,
            String callerRole,
            Integer callerJuzgado
    ) throws SQLException, IOException {

        String campo =
                valor(req.getParameter("campo"));

        String contenido =
                valor(req.getParameter("valor"));

        String excluir =
                valor(req.getParameter("idExcluir"));

        int idExcluir =
                excluir.isBlank() || "0".equals(excluir)
                        ? 0
                        : parsePositiveInt(
                        excluir,
                        "idExcluir"
                );

        if (idExcluir > 0
                && !canManageTargetUser(
                conn,
                idExcluir,
                callerRole,
                callerJuzgado,
                false
        )) {

            throw new SecurityException(
                    "No tiene permisos sobre el usuario indicado."
            );
        }

        if ("curp".equals(campo)
                && !curpDisponible) {

            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_OK,
                    Map.of(
                            "ok", false,
                            "duplicado", false,
                            "disponible", false,
                            "mensaje",
                            "La columna CURP aún no existe en Oracle."
                    )
            );

            return;
        }

        String columna = switch (campo) {

            case "correo" -> "CORREO";

            case "telefono" -> "TELEFONO_CONTACTO";

            case "curp" -> "CURP";

            default -> throw new IllegalArgumentException(
                    "Campo de validación no permitido."
            );
        };

        boolean duplicado =
                !contenido.isBlank()
                        && existeDuplicado(
                        conn,
                        columna,
                        contenido,
                        idExcluir
                );

        JsonResponseUtil.sendJson(
                resp,
                HttpServletResponse.SC_OK,
                Map.of(
                        "ok", true,
                        "disponible", true,
                        "duplicado", duplicado,
                        "mensaje",
                        duplicado
                                ? "Este dato ya está registrado."
                                : ""
                )
        );
    }

    private boolean existeDuplicado(
            Connection conn,
            String columna,
            String contenido,
            int excluirId
    ) throws SQLException {

        if (!Set.of(
                "CORREO",
                "TELEFONO_CONTACTO",
                "CURP",
                "CLAVE_EMPLEADO"
        ).contains(columna)) {

            throw new IllegalArgumentException(
                    "Campo no permitido."
            );
        }

        String sql =
                "SELECT COUNT(*) FROM USUARIOS "
                        + "WHERE UPPER(TRIM("
                        + columna
                        + ")) = UPPER(TRIM(?)) "
                        + "AND ID_USUARIO <> ?";

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, contenido);
            ps.setInt(2, excluirId);

            try (ResultSet rs = ps.executeQuery()) {

                return rs.next()
                        && rs.getInt(1) > 0;
            }
        }
    }

    private void validarUnicos(
            Connection conn,
            String correo,
            String telefono,
            String curp,
            boolean curpDisponible,
            int excluirId
    ) throws SQLException {

        if (existeDuplicado(
                conn,
                "CORREO",
                correo,
                excluirId
        )) {

            throw new IllegalArgumentException(
                    "El correo ya está registrado."
            );
        }

        if (existeDuplicado(
                conn,
                "TELEFONO_CONTACTO",
                telefono,
                excluirId
        )) {

            throw new IllegalArgumentException(
                    "El teléfono ya está registrado."
            );
        }

        if (curpDisponible
                && !curp.isBlank()
                && existeDuplicado(
                conn,
                "CURP",
                curp,
                excluirId
        )) {

            throw new IllegalArgumentException(
                    "La CURP ya está registrada."
            );
        }
    }

    // =====================================================
    // OPERACIONES ADMINISTRATIVAS
    // =====================================================

    @Override
    protected void doPost(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        req.setCharacterEncoding("UTF-8");

        HttpSession session =
                req.getSession(false);

        if (session == null
                || session.getAttribute("rol") == null
                || obtenerEnteroSesion(
                session,
                "idUsuario"
        ) == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "Sesión no válida."
            );

            return;
        }

        String callerRole =
                session.getAttribute("rol").toString();

        Integer callerJuzgado =
                obtenerEnteroSesion(
                        session,
                        "idJuzgado"
                );

        int callerId =
                obtenerEnteroSesion(
                        session,
                        "idUsuario"
                );

        if (getAllowedTargetRoles(callerRole).isEmpty()) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Sin permisos administrativos."
            );

            return;
        }

        if (!esSuperAdmin(callerRole)
                && callerJuzgado == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Su cuenta no tiene juzgado asignado."
            );

            return;
        }

        String accion =
                valor(req.getParameter("accion"));

        if (accion.isBlank()) {

            accion = "crear";
        }

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                validarAdministrador(
                        conn,
                        callerId,
                        callerRole,
                        callerJuzgado
                );

                String mensaje;

                int status =
                        HttpServletResponse.SC_OK;

                switch (accion) {

                    case "crear" -> {

                        mensaje = handleCreate(
                                req,
                                conn,
                                callerRole,
                                callerJuzgado,
                                callerId
                        );

                        status =
                                HttpServletResponse.SC_CREATED;
                    }

                    case "editar" -> {

                        mensaje = handleUpdate(
                                req,
                                conn,
                                callerRole,
                                callerJuzgado,
                                callerId
                        );
                    }

                    case "toggle" -> {

                        mensaje = handleToggle(
                                req,
                                conn,
                                callerRole,
                                callerJuzgado,
                                callerId
                        );
                    }

                    case "desbloquear" -> {

                        mensaje = handleUnlock(
                                req,
                                conn,
                                callerRole,
                                callerJuzgado,
                                callerId
                        );
                    }

                    default -> throw new IllegalArgumentException(
                            "Acción no permitida."
                    );
                }

                conn.commit();

                JsonResponseUtil.sendMessage(
                        resp,
                        status,
                        true,
                        mensaje
                );

            } catch (SQLException | RuntimeException e) {

                conn.rollback();

                throw e;
            }

        } catch (SecurityException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    e.getMessage()
            );

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );

        } catch (SQLException e) {

            log(
                    "Error en administración de usuarios Oracle.",
                    e
            );

            if (e.getErrorCode() == 1) {

                JsonResponseUtil.sendMessage(
                        resp,
                        HttpServletResponse.SC_CONFLICT,
                        false,
                        "Ya existe un usuario con los datos indicados."
                );

                return;
            }

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible completar la operación."
            );
        }
    }

    // =====================================================
    // CREAR USUARIO
    // =====================================================

    private String handleCreate(
            HttpServletRequest req,
            Connection conn,
            String callerRole,
            Integer callerJuzgado,
            int callerId
    ) throws SQLException {

        String nombre = obligatorio(
                req.getParameter("nombreCompleto"),
                "Nombre completo",
                600
        );

        String correo =
                normalizarCorreo(
                        req.getParameter("correo")
                );

        String telefono =
                normalizarTelefono(
                        req.getParameter("telefono")
                );

        String curp =
                valor(req.getParameter("curp"))
                        .toUpperCase(Locale.ROOT);

        String cargo =
                valor(req.getParameter("cargo"));

        String password =
                req.getParameter("password");

        String rolDestino =
                valor(req.getParameter("rol"));

        if (!isRoleAllowedForCaller(
                callerRole,
                rolDestino
        )) {

            throw new SecurityException(
                    "No está autorizado para registrar ese rol."
            );
        }

        validarPassword(password);

        boolean curpDisponible =
                existeColumnaCurp(conn);

        validarCurp(
                curp,
                curpDisponible
        );

        validarUnicos(
                conn,
                correo,
                telefono,
                curp,
                curpDisponible,
                0
        );

        if (cargo.isBlank()) {

            cargo = "Servidor Público Judicial";
        }

        validarLongitud(
                cargo,
                "Cargo",
                400
        );

        int idJuzgado =
                resolverJuzgado(
                        req,
                        conn,
                        callerRole,
                        callerJuzgado
                );

        int idRol =
                obtenerIdRol(
                        conn,
                        rolDestino
                );

        String claveGenerada =
                generarClaveUnica(
                        conn,
                        rolDestino,
                        nombre
                );

        String modulo =
                resolveModuloFromRole(rolDestino);

        String hash =
                BCrypt.hashpw(
                        password,
                        BCrypt.gensalt(12)
                );

        String sql = """
                INSERT INTO USUARIOS (
                    CLAVE_EMPLEADO,
                    NOMBRE_COMPLETO,
                    CORREO,
                    TELEFONO_CONTACTO,
                    CARGO_ESPECIFICO,
                    MODULO_ADSCRIPCION,
                    CONTRASENA_HASH,
                    ID_ROL,
                    ID_JUZGADO,
                    ACTIVO,
                    INTENTOS_FALLIDOS,
                    FECHA_CREACION
                """;

        if (curpDisponible) {

            sql += ", CURP";
        }

        sql += """
                )
                VALUES (
                    ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    1, 0, CURRENT_TIMESTAMP
                """;

        if (curpDisponible) {

            sql += ", ?";
        }

        sql += ")";

        long idUsuarioNuevo;

        try (PreparedStatement ps =
                     conn.prepareStatement(
                             sql,
                             new String[]{"ID_USUARIO"}
                     )) {

            ps.setString(1, claveGenerada);
            ps.setString(2, nombre);
            ps.setString(3, correo);
            ps.setString(4, telefono);
            ps.setString(5, cargo);
            ps.setString(6, modulo);
            ps.setString(7, hash);
            ps.setInt(8, idRol);
            ps.setInt(9, idJuzgado);

            if (curpDisponible) {

                ps.setString(
                        10,
                        curp.isBlank()
                                ? null
                                : curp
                );
            }

            exigirActualizacion(
                    ps,
                    "No se pudo registrar el usuario."
            );

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (!rs.next()) {

                    throw new SQLException(
                            "No se obtuvo el identificador del usuario."
                    );
                }

                idUsuarioNuevo = rs.getLong(1);
            }
        }

        registrarAuditoria(
                conn,
                callerId,
                idUsuarioNuevo,
                modulo,
                "CREAR_USUARIO",
                "Alta de usuario con clave "
                        + claveGenerada
        );

        return "Servidor público registrado correctamente. "
                + "Clave de empleado: "
                + claveGenerada;
    }

    // =====================================================
    // EDITAR USUARIO
    // =====================================================

    private String handleUpdate(
            HttpServletRequest req,
            Connection conn,
            String callerRole,
            Integer callerJuzgado,
            int callerId
    ) throws SQLException {

        int idUsuario =
                parsePositiveInt(
                        req.getParameter("idUsuario"),
                        "idUsuario"
                );

        if (!canManageTargetUser(
                conn,
                idUsuario,
                callerRole,
                callerJuzgado,
                true
        )) {

            throw new SecurityException(
                    "No tiene permisos sobre este usuario."
            );
        }

        String nombre = obligatorio(
                req.getParameter("nombreCompleto"),
                "Nombre completo",
                600
        );

        String correo =
                normalizarCorreo(
                        req.getParameter("correo")
                );

        String telefono =
                normalizarTelefono(
                        req.getParameter("telefono")
                );

        String curpParam =
                req.getParameter("curp");

        String curp =
                valor(curpParam)
                        .toUpperCase(Locale.ROOT);

        String cargo =
                valor(req.getParameter("cargo"));

        String rolDestino =
                valor(req.getParameter("rol"));

        String passwordNueva =
                req.getParameter("password");

        if (!isRoleAllowedForCaller(
                callerRole,
                rolDestino
        )) {

            throw new SecurityException(
                    "Rol destino no permitido."
            );
        }

        boolean curpDisponible =
                existeColumnaCurp(conn);

        validarCurp(
                curp,
                curpDisponible
        );

        validarUnicos(
                conn,
                correo,
                telefono,
                curp,
                curpDisponible,
                idUsuario
        );

        if (cargo.isBlank()) {

            cargo =
                    "Servidor Público Judicial";
        }

        validarLongitud(
                cargo,
                "Cargo",
                400
        );

        int idJuzgado =
                resolverJuzgado(
                        req,
                        conn,
                        callerRole,
                        callerJuzgado
                );

        int idRol =
                obtenerIdRol(
                        conn,
                        rolDestino
                );

        String modulo =
                resolveModuloFromRole(rolDestino);

        boolean cambiarPassword =
                passwordNueva != null
                        && !passwordNueva.isBlank();

        String hash = null;

        if (cambiarPassword) {

            validarPassword(passwordNueva);

            hash = BCrypt.hashpw(
                    passwordNueva,
                    BCrypt.gensalt(12)
            );
        }

        String sql = """
                UPDATE USUARIOS
                SET NOMBRE_COMPLETO = ?,
                    CORREO = ?,
                    TELEFONO_CONTACTO = ?,
                    CARGO_ESPECIFICO = ?,
                    MODULO_ADSCRIPCION = ?,
                    ID_ROL = ?,
                    ID_JUZGADO = ?
                """;

        boolean modificarCurp =
                curpDisponible
                        && curpParam != null;

        if (modificarCurp) {

            sql += ", CURP = ?";
        }

        if (cambiarPassword) {

            sql += ", CONTRASENA_HASH = ?";
        }

        sql += " WHERE ID_USUARIO = ?";

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            int indice = 1;

            ps.setString(indice++, nombre);
            ps.setString(indice++, correo);
            ps.setString(indice++, telefono);
            ps.setString(indice++, cargo);
            ps.setString(indice++, modulo);
            ps.setInt(indice++, idRol);
            ps.setInt(indice++, idJuzgado);

            if (modificarCurp) {

                ps.setString(
                        indice++,
                        curp.isBlank()
                                ? null
                                : curp
                );
            }

            if (cambiarPassword) {

                ps.setString(
                        indice++,
                        hash
                );
            }

            ps.setInt(
                    indice,
                    idUsuario
            );

            exigirActualizacion(
                    ps,
                    "No se pudo actualizar el usuario."
            );
        }

        if (cambiarPassword) {

            invalidarRecuperaciones(
                    conn,
                    idUsuario
            );
        }

        registrarAuditoria(
                conn,
                callerId,
                idUsuario,
                modulo,
                "EDITAR_USUARIO",
                "Actualización de datos administrativos."
        );

        if (cambiarPassword) {

            registrarAuditoria(
                    conn,
                    callerId,
                    idUsuario,
                    modulo,
                    "CAMBIO_PASSWORD",
                    "Contraseña actualizada por administrador."
            );
        }

        return "Información del servidor público actualizada correctamente.";
    }

    // =====================================================
    // ACTIVAR Y DESACTIVAR USUARIOS
    // =====================================================

    private String handleToggle(
            HttpServletRequest req,
            Connection conn,
            String callerRole,
            Integer callerJuzgado,
            int callerId
    ) throws SQLException {

        int idUsuario =
                parsePositiveInt(
                        req.getParameter("idUsuario"),
                        "idUsuario"
                );

        if (!canManageTargetUser(
                conn,
                idUsuario,
                callerRole,
                callerJuzgado,
                true
        )) {

            throw new SecurityException(
                    "No tiene permisos sobre este usuario."
            );
        }

        String consulta = """
                SELECT ACTIVO, MODULO_ADSCRIPCION
                FROM USUARIOS
                WHERE ID_USUARIO = ?
                """;

        boolean activoAnterior;

        String modulo;

        try (PreparedStatement ps =
                     conn.prepareStatement(consulta)) {

            ps.setInt(1, idUsuario);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El usuario no existe."
                    );
                }

                activoAnterior =
                        rs.getInt("ACTIVO") == 1;

                modulo =
                        valor(
                                rs.getString(
                                        "MODULO_ADSCRIPCION"
                                )
                        );
            }
        }

        String sql = """
                UPDATE USUARIOS
                SET ACTIVO = ?
                WHERE ID_USUARIO = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(
                    1,
                    activoAnterior ? 0 : 1
            );

            ps.setInt(2, idUsuario);

            exigirActualizacion(
                    ps,
                    "No fue posible modificar el estado."
            );
        }

        if (activoAnterior) {

            invalidarRecuperaciones(
                    conn,
                    idUsuario
            );
        }

        registrarAuditoria(
                conn,
                callerId,
                idUsuario,
                modulo,
                activoAnterior
                        ? "DESACTIVAR_USUARIO"
                        : "ACTIVAR_USUARIO",
                activoAnterior
                        ? "Cuenta desactivada."
                        : "Cuenta reactivada."
        );

        return activoAnterior
                ? "Cuenta desactivada correctamente."
                : "Cuenta reactivada correctamente.";
    }

    // =====================================================
    // DESBLOQUEAR CUENTA
    // =====================================================

    private String handleUnlock(
            HttpServletRequest req,
            Connection conn,
            String callerRole,
            Integer callerJuzgado,
            int callerId
    ) throws SQLException {

        int idUsuario =
                parsePositiveInt(
                        req.getParameter("idUsuario"),
                        "idUsuario"
                );

        if (!canManageTargetUser(
                conn,
                idUsuario,
                callerRole,
                callerJuzgado,
                true
        )) {

            throw new SecurityException(
                    "No tiene permisos para desbloquear este usuario."
            );
        }

        String sql = """
                UPDATE USUARIOS
                SET INTENTOS_FALLIDOS = 0,
                    BLOQUEADO_HASTA = NULL
                WHERE ID_USUARIO = ?
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);

            exigirActualizacion(
                    ps,
                    "El usuario no existe o está desactivado."
            );
        }

        registrarAuditoria(
                conn,
                callerId,
                idUsuario,
                resolveModuloFromRole(callerRole),
                "DESBLOQUEAR_USUARIO",
                "Intentos fallidos restablecidos."
        );

        return "Cuenta desbloqueada exitosamente.";
    }

    // =====================================================
    // VALIDAR PERMISOS SOBRE USUARIO
    // =====================================================

    private boolean canManageTargetUser(
            Connection conn,
            int targetUserId,
            String callerRole,
            Integer callerJuzgado,
            boolean bloquear
    ) throws SQLException {

        String sql = """
                SELECT r.NOMBRE AS ROL,
                       u.ID_JUZGADO
                FROM USUARIOS u
                INNER JOIN ROLES r
                    ON r.ID_ROL = u.ID_ROL
                WHERE u.ID_USUARIO = ?
                """;

        if (bloquear) {

            sql += " FOR UPDATE OF u.ID_USUARIO";
        }

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, targetUserId);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    return false;
                }

                String rolDestino =
                        rs.getString("ROL");

                if (!isRoleAllowedForCaller(
                        callerRole,
                        rolDestino
                )) {

                    return false;
                }

                int idJuzgado =
                        rs.getInt("ID_JUZGADO");

                Integer juzgadoDestino =
                        rs.wasNull()
                                ? null
                                : idJuzgado;

                if (!esSuperAdmin(callerRole)) {

                    return callerJuzgado != null
                            && Objects.equals(
                            callerJuzgado,
                            juzgadoDestino
                    );
                }

                return true;
            }
        }
    }

    // =====================================================
    // RESOLVER JUZGADO
    // =====================================================

    private int resolverJuzgado(
            HttpServletRequest req,
            Connection conn,
            String callerRole,
            Integer callerJuzgado
    ) throws SQLException {

        int idJuzgado;

        if (esSuperAdmin(callerRole)) {

            idJuzgado = parsePositiveInt(
                    req.getParameter("idJuzgado"),
                    "idJuzgado"
            );

        } else {

            if (callerJuzgado == null) {

                throw new SecurityException(
                        "Su cuenta no tiene juzgado asignado."
                );
            }

            String solicitado =
                    valor(
                            req.getParameter(
                                    "idJuzgado"
                            )
                    );

            if (!solicitado.isBlank()
                    && parsePositiveInt(
                    solicitado,
                    "idJuzgado"
            ) != callerJuzgado) {

                throw new SecurityException(
                        "No puede administrar usuarios de otro juzgado."
                );
            }

            idJuzgado = callerJuzgado;
        }

        String sql = """
                SELECT ID_JUZGADO
                FROM JUZGADOS
                WHERE ID_JUZGADO = ?
                  AND ACTIVO = 1
                FOR UPDATE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El juzgado no existe o está inactivo."
                    );
                }
            }
        }

        return idJuzgado;
    }

    // =====================================================
    // GENERAR CLAVE DE EMPLEADO
    // =====================================================

    private String generarClaveUnica(
            Connection conn,
            String rol,
            String nombre
    ) throws SQLException {

        for (int intento = 0;
             intento < 10;
             intento++) {

            String clave =
                    EmployeeCodeUtil.generateCode(
                            rol,
                            nombre
                    );

            if (clave == null || clave.isBlank()) {

                throw new SQLException(
                        "No se pudo generar la clave de empleado."
                );
            }

            if (!existeDuplicado(
                    conn,
                    "CLAVE_EMPLEADO",
                    clave,
                    0
            )) {

                return clave;
            }
        }

        throw new SQLException(
                "No se pudo generar una clave de empleado única."
        );
    }

    // =====================================================
    // INVALIDAR TOKENS DE RECUPERACION
    // =====================================================

    private void invalidarRecuperaciones(
            Connection conn,
            int idUsuario
    ) throws SQLException {

        String sql = """
                UPDATE RECUPERACION_PASSWORD
                SET UTILIZADO = 1,
                    FECHA_UTILIZACION = CURRENT_TIMESTAMP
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
    // AUDITORIA
    // =====================================================

    private void registrarAuditoria(
            Connection conn,
            int responsable,
            long idUsuario,
            String modulo,
            String accion,
            String detalle
    ) throws SQLException {

        String sql = """
                INSERT INTO AUDITORIA (
                    ID_USUARIO,
                    MODULO,
                    ENTIDAD,
                    ID_REGISTRO_AFECTADO,
                    ACCION,
                    DETALLE,
                    FECHA_EVENTO
                )
                VALUES (
                    ?, ?, 'USUARIOS', ?, ?, ?,
                    CURRENT_TIMESTAMP
                )
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(
                    1,
                    responsable
            );

            ps.setString(
                    2,
                    valor(modulo).isBlank()
                            ? "GLOBAL"
                            : modulo
            );

            ps.setString(
                    3,
                    String.valueOf(idUsuario)
            );

            ps.setString(
                    4,
                    accion
            );

            ps.setString(
                    5,
                    detalle
            );

            exigirActualizacion(
                    ps,
                    "No se pudo registrar la auditoría."
            );
        }
    }

    // =====================================================
    // VALIDACIONES
    // =====================================================

    private String normalizarCorreo(String correo) {

        String resultado =
                valor(correo)
                        .toLowerCase(Locale.ROOT);

        if (resultado.isBlank()
                || !resultado.matches(
                "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"
        )) {

            throw new IllegalArgumentException(
                    "El correo electrónico no es válido."
            );
        }

        return resultado;
    }

    private String normalizarTelefono(
            String telefono
    ) {

        String resultado =
                valor(telefono)
                        .replaceAll("[\\s()-]", "");

        if (!resultado.matches("\\d{10}")) {

            throw new IllegalArgumentException(
                    "El teléfono debe contener 10 dígitos."
            );
        }

        return resultado;
    }

    private void validarCurp(
            String curp,
            boolean disponible
    ) {

        if (curp.isBlank()) {

            return;
        }

        if (!disponible) {

            throw new IllegalArgumentException(
                    "La columna CURP todavía no está disponible en Oracle."
            );
        }

        String patron =
                "[A-Z]{4}\\d{6}[HM][A-Z]{5}[A-Z0-9]\\d";

        if (!curp.matches(patron)) {

            throw new IllegalArgumentException(
                    "La CURP no tiene un formato válido."
            );
        }
    }

    private void validarPassword(
            String password
    ) {

        if (password == null
                || password.isBlank()
                || password.length() < 8) {

            throw new IllegalArgumentException(
                    "La contraseña debe contener al menos 8 caracteres."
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

    private String obligatorio(
            String texto,
            String campo,
            int longitudMaxima
    ) {

        String resultado =
                valor(texto);

        if (resultado.isBlank()) {

            throw new IllegalArgumentException(
                    campo + " es obligatorio."
            );
        }

        validarLongitud(
                resultado,
                campo,
                longitudMaxima
        );

        return resultado;
    }

    private void validarLongitud(
            String texto,
            String campo,
            int maximo
    ) {

        if (texto.length() > maximo) {

            throw new IllegalArgumentException(
                    campo + " supera la longitud permitida."
            );
        }
    }

    private int parsePositiveInt(
            String value,
            String fieldName
    ) {

        try {

            int numero =
                    Integer.parseInt(
                            valor(value)
                    );

            if (numero > 0) {

                return numero;
            }

        } catch (NumberFormatException ignored) {
        }

        throw new IllegalArgumentException(
                "El campo "
                        + fieldName
                        + " debe ser un entero positivo."
        );
    }

    private String valor(String texto) {

        return texto == null
                ? ""
                : texto.trim();
    }

    private void exigirActualizacion(
            PreparedStatement ps,
            String mensaje
    ) throws SQLException {

        if (ps.executeUpdate() != 1) {

            throw new IllegalArgumentException(mensaje);
        }
    }
}
