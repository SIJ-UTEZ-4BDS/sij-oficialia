
package mx.edu.utez.sij.controller.admin;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.core.util.JsonResponseUtil;

import java.io.IOException;
import java.sql.*;
import java.util.*;

@WebServlet("/api/admin/catalogos")
public class CatalogoAdminServlet extends HttpServlet {

    // =====================================================
    // VALIDACION DE PERMISOS
    // =====================================================

    private boolean tieneAcceso(String rol) {

        return "SUPER_ADMIN".equals(rol)
                || "ADMIN_OFICIALIA".equals(rol)
                || "OPERADOR_OFICIALIA".equals(rol);
    }

    private boolean esAdministrador(String rol) {

        return "SUPER_ADMIN".equals(rol)
                || "ADMIN_OFICIALIA".equals(rol);
    }

    private String obtenerRol(HttpSession session) {

        if (session == null
                || session.getAttribute("idUsuario") == null) {

            return null;
        }

        Object rol = session.getAttribute("rol");

        return rol == null ? null : rol.toString();
    }

    // =====================================================
    // CONSULTAR CATALOGOS
    // =====================================================

    @Override
    protected void doGet(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        HttpSession session = req.getSession(false);

        String rol = obtenerRol(session);

        if (rol == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "No autenticado."
            );

            return;
        }

        if (!tieneAcceso(rol)) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "No tiene acceso al catalogo de Oficialia."
            );

            return;
        }

        String accion = req.getParameter("accion");

        try (Connection conn = ConexionOracle.getConnection()) {

            if ("validarDuplicado".equals(accion)) {

                validarDuplicado(req, resp, conn);

                return;
            }

            List<Map<String, Object>> materias =
                    consultarMaterias(conn);

            List<Map<String, Object>> distritos =
                    consultarDistritos(conn);

            List<Map<String, Object>> juzgados =
                    consultarJuzgados(conn);

            Map<String, Object> respuesta =
                    new HashMap<>();

            respuesta.put("ok", true);
            respuesta.put("materias", materias);
            respuesta.put("distritos", distritos);
            respuesta.put("juzgados", juzgados);

            respuesta.put(
                    "distritoCercanoDisponible",
                    false
            );

            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_OK,
                    respuesta
            );

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );

        } catch (SQLException e) {

            log("Error al consultar catalogos en Oracle.", e);

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible consultar los catalogos."
            );
        }
    }

    // =====================================================
    // CONSULTAR MATERIAS
    // =====================================================

    private List<Map<String, Object>> consultarMaterias(
            Connection conn
    ) throws SQLException {

        List<Map<String, Object>> materias =
                new ArrayList<>();

        String sql = """
                SELECT ID_MATERIA,
                       NOMBRE,
                       CODIGO,
                       DESCRIPCION,
                       ACTIVO
                FROM MATERIAS
                ORDER BY ID_MATERIA
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql);

             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {

                Map<String, Object> materia =
                        new HashMap<>();

                materia.put(
                        "idMateria",
                        rs.getInt("ID_MATERIA")
                );

                materia.put(
                        "nombreMateria",
                        rs.getString("NOMBRE")
                );

                materia.put(
                        "codigo",
                        valor(rs.getString("CODIGO"))
                );

                materia.put(
                        "descripcion",
                        valor(rs.getString("DESCRIPCION"))
                );

                materia.put(
                        "activo",
                        rs.getInt("ACTIVO") == 1
                );

                materias.add(materia);
            }
        }

        return materias;
    }

    // =====================================================
    // CONSULTAR DISTRITOS
    // =====================================================

    private List<Map<String, Object>> consultarDistritos(
            Connection conn
    ) throws SQLException {

        List<Map<String, Object>> distritos =
                new ArrayList<>();

        String sql = """
                SELECT ID_DISTRITO,
                       NOMBRE,
                       CODIGO,
                       CABECERA,
                       ACTIVO
                FROM DISTRITOS
                ORDER BY ID_DISTRITO
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql);

             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {

                Map<String, Object> distrito =
                        new HashMap<>();

                distrito.put(
                        "idDistrito",
                        rs.getInt("ID_DISTRITO")
                );

                distrito.put(
                        "nombreDistrito",
                        rs.getString("NOMBRE")
                );

                distrito.put(
                        "codigo",
                        valor(rs.getString("CODIGO"))
                );

                distrito.put(
                        "municipio",
                        valor(rs.getString("CABECERA"))
                );

                distrito.put(
                        "cabecera",
                        valor(rs.getString("CABECERA"))
                );

                distrito.put(
                        "idDistritoCercano",
                        null
                );

                distrito.put(
                        "nombreCercano",
                        "Sin configurar"
                );

                distrito.put(
                        "activo",
                        rs.getInt("ACTIVO") == 1
                );

                distritos.add(distrito);
            }
        }

        return distritos;
    }

    // =====================================================
    // CONSULTAR JUZGADOS
    // =====================================================

    private List<Map<String, Object>> consultarJuzgados(
            Connection conn
    ) throws SQLException {

        List<Map<String, Object>> juzgados =
                new ArrayList<>();

        String sql = """
                SELECT j.ID_JUZGADO,
                       j.NUMERO_JUZGADO,
                       j.NOMBRE,
                       j.ID_DISTRITO,
                       d.NOMBRE AS NOMBRE_DISTRITO,
                       j.ACTIVO
                FROM JUZGADOS j
                LEFT JOIN DISTRITOS d
                    ON d.ID_DISTRITO = j.ID_DISTRITO
                ORDER BY j.ID_JUZGADO DESC
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql);

             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {

                int idJuzgado =
                        rs.getInt("ID_JUZGADO");

                Map<String, Object> juzgado =
                        new HashMap<>();

                juzgado.put("idJuzgado", idJuzgado);

                juzgado.put(
                        "numeroJuzgado",
                        valor(rs.getString("NUMERO_JUZGADO"))
                );

                juzgado.put(
                        "nombreJuzgado",
                        rs.getString("NOMBRE")
                );

                int idDistrito =
                        rs.getInt("ID_DISTRITO");

                juzgado.put(
                        "idDistrito",
                        rs.wasNull() ? null : idDistrito
                );

                juzgado.put(
                        "distrito",
                        valor(rs.getString("NOMBRE_DISTRITO"))
                );

                List<Map<String, Object>> materias =
                        consultarMateriasJuzgado(
                                conn,
                                idJuzgado
                        );

                juzgado.put("materias", materias);

                List<String> nombres =
                        new ArrayList<>();

                for (Map<String, Object> materia : materias) {

                    nombres.add(
                            String.valueOf(
                                    materia.get("nombreMateria")
                            )
                    );
                }

                juzgado.put(
                        "materia",
                        nombres.isEmpty()
                                ? "Sin mesas asignadas"
                                : String.join(", ", nombres)
                );

                juzgado.put(
                        "activo",
                        rs.getInt("ACTIVO") == 1
                );

                juzgados.add(juzgado);
            }
        }

        return juzgados;
    }

    private List<Map<String, Object>> consultarMateriasJuzgado(
            Connection conn,
            int idJuzgado
    ) throws SQLException {

        List<Map<String, Object>> materias =
                new ArrayList<>();

        String sql = """
                SELECT DISTINCT
                       m.ID_MATERIA,
                       m.NOMBRE
                FROM MESAS me
                INNER JOIN MATERIAS m
                    ON m.ID_MATERIA = me.ID_MATERIA
                WHERE me.ID_JUZGADO = ?
                  AND m.ACTIVO = 1
                  AND UPPER(TRIM(me.ESTADO))
                      IN ('ACTIVA', 'ACTIVO', 'DISPONIBLE')
                ORDER BY m.NOMBRE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    Map<String, Object> materia =
                            new HashMap<>();

                    materia.put(
                            "idMateria",
                            rs.getInt("ID_MATERIA")
                    );

                    materia.put(
                            "nombreMateria",
                            rs.getString("NOMBRE")
                    );

                    materias.add(materia);
                }
            }
        }

        return materias;
    }

    // =====================================================
    // VALIDACION DE DUPLICADOS
    // =====================================================

    private void validarDuplicado(
            HttpServletRequest req,
            HttpServletResponse resp,
            Connection conn
    ) throws SQLException, IOException {

        String tipo = valor(req.getParameter("tipo"));

        String contenido = valor(req.getParameter("valor"));

        if (contenido.isBlank()) {

            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_OK,
                    Map.of(
                            "ok", true,
                            "duplicado", false
                    )
            );

            return;
        }

        String parametroId = switch (tipo) {

            case "materia" -> "idMateria";

            case "distrito" -> "idDistrito";

            case "juzgado" -> "idJuzgado";

            default -> throw new IllegalArgumentException(
                    "Tipo de catalogo no valido."
            );
        };

        String idParam = req.getParameter(parametroId);

        if (valor(idParam).isBlank()) {

            idParam = req.getParameter("id");
        }

        Integer excluirId = enteroOpcional(idParam);

        boolean duplicado = existeDuplicado(
                conn,
                tipo,
                contenido,
                excluirId
        );

        Map<String, Object> respuesta =
                new HashMap<>();

        respuesta.put("ok", true);
        respuesta.put("duplicado", duplicado);

        respuesta.put(
                "mensaje",
                duplicado
                        ? "Este nombre o clave ya existe en el catalogo."
                        : ""
        );

        JsonResponseUtil.sendJson(
                resp,
                HttpServletResponse.SC_OK,
                respuesta
        );
    }

    private boolean existeDuplicado(
            Connection conn,
            String tipo,
            String contenido,
            Integer excluirId
    ) throws SQLException {

        String tabla;
        String columna;
        String columnaId;

        switch (tipo) {

            case "materia" -> {

                tabla = "MATERIAS";
                columna = "NOMBRE";
                columnaId = "ID_MATERIA";
            }

            case "distrito" -> {

                tabla = "DISTRITOS";
                columna = "NOMBRE";
                columnaId = "ID_DISTRITO";
            }

            case "juzgado" -> {

                tabla = "JUZGADOS";
                columna = "NUMERO_JUZGADO";
                columnaId = "ID_JUZGADO";
            }

            default -> throw new IllegalArgumentException(
                    "Catalogo no valido."
            );
        }

        String sql = "SELECT COUNT(*) FROM "
                + tabla
                + " WHERE UPPER(TRIM("
                + columna
                + ")) = UPPER(TRIM(?))";

        if (excluirId != null) {

            sql += " AND " + columnaId + " <> ?";
        }

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, contenido.trim());

            if (excluirId != null) {

                ps.setInt(2, excluirId);
            }

            try (ResultSet rs = ps.executeQuery()) {

                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private void exigirNoDuplicado(
            Connection conn,
            String tipo,
            String contenido,
            Integer excluirId
    ) throws SQLException {

        if (existeDuplicado(
                conn,
                tipo,
                contenido,
                excluirId
        )) {

            throw new IllegalArgumentException(
                    "El nombre o clave ya existe en el catalogo."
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

        String rol = obtenerRol(session);

        if (rol == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "No autenticado."
            );

            return;
        }

        if (!esAdministrador(rol)) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Requiere permisos de Administrador."
            );

            return;
        }

        String accion =
                valor(req.getParameter("accion"));

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                String mensaje;

                int estado = HttpServletResponse.SC_OK;

                switch (accion) {

                    case "crearMateria" -> {

                        crearMateria(conn, req);

                        mensaje =
                                "Materia registrada correctamente.";

                        estado =
                                HttpServletResponse.SC_CREATED;
                    }

                    case "editarMateria" -> {

                        editarMateria(conn, req);

                        mensaje =
                                "Materia modificada correctamente.";
                    }

                    case "eliminarMateria",
                         "desactivarMateria" -> {

                        cambiarEstado(
                                conn,
                                "materia",
                                enteroRequerido(
                                        req.getParameter("idMateria")
                                ),
                                false
                        );

                        mensaje =
                                "Materia desactivada correctamente.";
                    }

                    case "activarMateria" -> {

                        cambiarEstado(
                                conn,
                                "materia",
                                enteroRequerido(
                                        req.getParameter("idMateria")
                                ),
                                true
                        );

                        mensaje =
                                "Materia reactivada correctamente.";
                    }

                    case "crearDistrito" -> {

                        crearDistrito(conn, req);

                        mensaje =
                                "Nuevo Distrito Judicial registrado.";

                        estado =
                                HttpServletResponse.SC_CREATED;
                    }

                    case "editarDistrito" -> {

                        editarDistrito(conn, req);

                        mensaje =
                                "Distrito modificado correctamente.";
                    }

                    case "eliminarDistrito",
                         "desactivarDistrito" -> {

                        cambiarEstado(
                                conn,
                                "distrito",
                                enteroRequerido(
                                        req.getParameter("idDistrito")
                                ),
                                false
                        );

                        mensaje =
                                "Distrito desactivado correctamente.";
                    }

                    case "activarDistrito" -> {

                        cambiarEstado(
                                conn,
                                "distrito",
                                enteroRequerido(
                                        req.getParameter("idDistrito")
                                ),
                                true
                        );

                        mensaje =
                                "Distrito reactivado correctamente.";
                    }

                    case "crearJuzgado" -> {

                        crearJuzgado(conn, req);

                        mensaje =
                                "Juzgado registrado correctamente.";

                        estado =
                                HttpServletResponse.SC_CREATED;
                    }

                    case "editarJuzgado" -> {

                        editarJuzgado(conn, req);

                        mensaje =
                                "Juzgado modificado correctamente.";
                    }

                    case "eliminarJuzgado",
                         "desactivarJuzgado" -> {

                        cambiarEstado(
                                conn,
                                "juzgado",
                                enteroRequerido(
                                        req.getParameter("idJuzgado")
                                ),
                                false
                        );

                        mensaje =
                                "Juzgado desactivado correctamente.";
                    }

                    case "activarJuzgado" -> {

                        cambiarEstado(
                                conn,
                                "juzgado",
                                enteroRequerido(
                                        req.getParameter("idJuzgado")
                                ),
                                true
                        );

                        mensaje =
                                "Juzgado reactivado correctamente.";
                    }

                    default -> throw new IllegalArgumentException(
                            "Accion de catalogo no reconocida."
                    );
                }

                conn.commit();

                JsonResponseUtil.sendMessage(
                        resp,
                        estado,
                        true,
                        mensaje
                );

            } catch (SQLException | RuntimeException e) {

                conn.rollback();

                throw e;
            }

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );

        } catch (SQLException e) {

            log("Error en catalogos de Oracle.", e);

            if (e.getErrorCode() == 1) {

                JsonResponseUtil.sendMessage(
                        resp,
                        HttpServletResponse.SC_CONFLICT,
                        false,
                        "El registro ya existe en el catalogo."
                );

                return;
            }

            if (e.getErrorCode() == 2291
                    || e.getErrorCode() == 2292) {

                JsonResponseUtil.sendMessage(
                        resp,
                        HttpServletResponse.SC_CONFLICT,
                        false,
                        "La operacion afecta registros relacionados."
                );

                return;
            }

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible completar la operacion."
            );
        }
    }

    // =====================================================
    // CREAR MATERIA
    // =====================================================

    private void crearMateria(
            Connection conn,
            HttpServletRequest req
    ) throws SQLException {

        String nombre = obligatorio(
                req.getParameter("nombreMateria"),
                "Nombre de la materia",
                100
        );

        String codigo = valor(
                req.getParameter("codigo")
        );

        String descripcion = valor(
                req.getParameter("descripcion")
        );

        validarLongitud(codigo, "Codigo", 80);

        validarLongitud(
                descripcion,
                "Descripcion",
                2000
        );

        exigirNoDuplicado(
                conn,
                "materia",
                nombre,
                null
        );

        String sql = """
                INSERT INTO MATERIAS (
                    NOMBRE,
                    CODIGO,
                    DESCRIPCION,
                    ACTIVO
                )
                VALUES (?, ?, ?, 1)
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, nombre);
            ps.setString(2, codigo);
            ps.setString(3, descripcion);

            exigirActualizacion(
                    ps,
                    "No se pudo registrar la materia."
            );
        }
    }

    // =====================================================
    // EDITAR MATERIA
    // =====================================================

    private void editarMateria(
            Connection conn,
            HttpServletRequest req
    ) throws SQLException {

        int id = enteroRequerido(
                req.getParameter("idMateria")
        );

        String nombre = obligatorio(
                req.getParameter("nombreMateria"),
                "Nombre de la materia",
                100
        );

        String codigo = req.getParameter("codigo");

        String descripcion =
                req.getParameter("descripcion");

        validarLongitud(
                valor(codigo),
                "Codigo",
                80
        );

        validarLongitud(
                valor(descripcion),
                "Descripcion",
                2000
        );

        exigirNoDuplicado(
                conn,
                "materia",
                nombre,
                id
        );

        String sql = """
                UPDATE MATERIAS
                SET NOMBRE = ?,
                    CODIGO = CASE
                        WHEN ? = 1 THEN ?
                        ELSE CODIGO
                    END,
                    DESCRIPCION = CASE
                        WHEN ? = 1 THEN ?
                        ELSE DESCRIPCION
                    END
                WHERE ID_MATERIA = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, nombre);

            ps.setInt(
                    2,
                    codigo == null ? 0 : 1
            );

            ps.setString(3, codigo);

            ps.setInt(
                    4,
                    descripcion == null ? 0 : 1
            );

            ps.setString(5, descripcion);

            ps.setInt(6, id);

            exigirActualizacion(
                    ps,
                    "La materia no existe."
            );
        }
    }

    // =====================================================
    // CREAR DISTRITO
    // =====================================================

    private void crearDistrito(
            Connection conn,
            HttpServletRequest req
    ) throws SQLException {

        String nombre = obligatorio(
                req.getParameter("nombreDistrito"),
                "Nombre del distrito",
                100
        );

        String municipio = obligatorio(
                req.getParameter("municipio"),
                "Municipio cabecera",
                480
        );

        String codigo =
                valor(req.getParameter("codigo"));

        validarLongitud(
                codigo,
                "Codigo",
                80
        );

        validarDistritoCercano(req);

        exigirNoDuplicado(
                conn,
                "distrito",
                nombre,
                null
        );

        String sql = """
                INSERT INTO DISTRITOS (
                    NOMBRE,
                    CODIGO,
                    CABECERA,
                    ACTIVO
                )
                VALUES (?, ?, ?, 1)
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, nombre);
            ps.setString(2, codigo);
            ps.setString(3, municipio);

            exigirActualizacion(
                    ps,
                    "No se pudo registrar el distrito."
            );
        }
    }

    // =====================================================
    // EDITAR DISTRITO
    // =====================================================

    private void editarDistrito(
            Connection conn,
            HttpServletRequest req
    ) throws SQLException {

        int id = enteroRequerido(
                req.getParameter("idDistrito")
        );

        String nombre = obligatorio(
                req.getParameter("nombreDistrito"),
                "Nombre del distrito",
                100
        );

        String municipio = obligatorio(
                req.getParameter("municipio"),
                "Municipio cabecera",
                480
        );

        String codigo =
                req.getParameter("codigo");

        validarLongitud(
                valor(codigo),
                "Codigo",
                80
        );

        validarDistritoCercano(req);

        exigirNoDuplicado(
                conn,
                "distrito",
                nombre,
                id
        );

        String sql = """
                UPDATE DISTRITOS
                SET NOMBRE = ?,
                    CABECERA = ?,
                    CODIGO = CASE
                        WHEN ? = 1 THEN ?
                        ELSE CODIGO
                    END
                WHERE ID_DISTRITO = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, nombre);
            ps.setString(2, municipio);

            ps.setInt(
                    3,
                    codigo == null ? 0 : 1
            );

            ps.setString(4, codigo);
            ps.setInt(5, id);

            exigirActualizacion(
                    ps,
                    "El distrito no existe."
            );
        }
    }

    private void validarDistritoCercano(
            HttpServletRequest req
    ) {

        String idCercano =
                valor(
                        req.getParameter(
                                "idDistritoCercano"
                        )
                );

        if (!idCercano.isBlank()
                && !"0".equals(idCercano)) {

            throw new IllegalArgumentException(
                    "La base compartida aun no permite configurar "
                            + "un distrito cercano."
            );
        }
    }

    // =====================================================
    // CREAR JUZGADO
    // =====================================================

    private void crearJuzgado(
            Connection conn,
            HttpServletRequest req
    ) throws SQLException {

        String clave = obligatorio(
                req.getParameter("numeroJuzgado"),
                "Numero del juzgado",
                160
        ).toUpperCase(Locale.ROOT);

        String nombre = obligatorio(
                req.getParameter("nombreJuzgado"),
                "Nombre del juzgado",
                150
        );

        int idDistrito = enteroRequerido(
                req.getParameter("idDistrito")
        );

        validarDistritoActivo(
                conn,
                idDistrito
        );

        exigirNoDuplicado(
                conn,
                "juzgado",
                clave,
                null
        );

        String sql = """
                INSERT INTO JUZGADOS (
                    NUMERO_JUZGADO,
                    NOMBRE,
                    ID_DISTRITO,
                    ACTIVO
                )
                VALUES (?, ?, ?, 1)
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, clave);
            ps.setString(2, nombre);
            ps.setInt(3, idDistrito);

            exigirActualizacion(
                    ps,
                    "No se pudo registrar el juzgado."
            );
        }
    }

    // =====================================================
    // EDITAR JUZGADO
    // =====================================================

    private void editarJuzgado(
            Connection conn,
            HttpServletRequest req
    ) throws SQLException {

        int idJuzgado = enteroRequerido(
                req.getParameter("idJuzgado")
        );

        String clave = obligatorio(
                req.getParameter("numeroJuzgado"),
                "Numero del juzgado",
                160
        ).toUpperCase(Locale.ROOT);

        String nombre = obligatorio(
                req.getParameter("nombreJuzgado"),
                "Nombre del juzgado",
                150
        );

        int idDistrito = enteroRequerido(
                req.getParameter("idDistrito")
        );

        validarDistritoActivo(
                conn,
                idDistrito
        );

        exigirNoDuplicado(
                conn,
                "juzgado",
                clave,
                idJuzgado
        );

        String sql = """
                UPDATE JUZGADOS
                SET NUMERO_JUZGADO = ?,
                    NOMBRE = ?,
                    ID_DISTRITO = ?
                WHERE ID_JUZGADO = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, clave);
            ps.setString(2, nombre);
            ps.setInt(3, idDistrito);
            ps.setInt(4, idJuzgado);

            exigirActualizacion(
                    ps,
                    "El juzgado no existe."
            );
        }
    }

    // =====================================================
    // VALIDAR DISTRITO ACTIVO
    // =====================================================

    private void validarDistritoActivo(
            Connection conn,
            int idDistrito
    ) throws SQLException {

        String sql = """
                SELECT ID_DISTRITO
                FROM DISTRITOS
                WHERE ID_DISTRITO = ?
                  AND ACTIVO = 1
                FOR UPDATE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idDistrito);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El distrito seleccionado no existe "
                                    + "o esta inactivo."
                    );
                }
            }
        }
    }

    // =====================================================
    // BAJAS LOGICAS Y REACTIVACION
    // =====================================================

    private void cambiarEstado(
            Connection conn,
            String tipo,
            int id,
            boolean activar
    ) throws SQLException {

        String tabla;
        String columnaId;

        switch (tipo) {

            case "materia" -> {

                tabla = "MATERIAS";
                columnaId = "ID_MATERIA";
            }

            case "distrito" -> {

                tabla = "DISTRITOS";
                columnaId = "ID_DISTRITO";
            }

            case "juzgado" -> {

                tabla = "JUZGADOS";
                columnaId = "ID_JUZGADO";
            }

            default -> throw new IllegalArgumentException(
                    "Catalogo no valido."
            );
        }

        String consulta = "SELECT ACTIVO FROM "
                + tabla
                + " WHERE "
                + columnaId
                + " = ? FOR UPDATE";

        try (PreparedStatement ps =
                     conn.prepareStatement(consulta)) {

            ps.setInt(1, id);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El registro no existe."
                    );
                }
            }
        }

        if (!activar) {

            validarDependencias(
                    conn,
                    tipo,
                    id
            );
        }

        if (activar && "juzgado".equals(tipo)) {

            validarDistritoDeJuzgado(
                    conn,
                    id
            );
        }

        String sql = "UPDATE "
                + tabla
                + " SET ACTIVO = ? WHERE "
                + columnaId
                + " = ?";

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(
                    1,
                    activar ? 1 : 0
            );

            ps.setInt(2, id);

            exigirActualizacion(
                    ps,
                    "No se pudo cambiar el estado del registro."
            );
        }
    }

    // =====================================================
    // PROTEGER REGISTROS RELACIONADOS
    // =====================================================

    private void validarDependencias(
            Connection conn,
            String tipo,
            int id
    ) throws SQLException {

        if ("materia".equals(tipo)) {

            if (tieneRegistros(
                    conn,
                    """
                    SELECT COUNT(*)
                    FROM MESAS
                    WHERE ID_MATERIA = ?
                      AND UPPER(TRIM(ESTADO))
                          IN ('ACTIVA', 'ACTIVO', 'DISPONIBLE')
                    """,
                    id
            )) {

                throw new IllegalArgumentException(
                        "No se puede desactivar la materia "
                                + "porque tiene mesas activas."
                );
            }

            if (tieneRegistros(
                    conn,
                    """
                    SELECT COUNT(*)
                    FROM OFICIALIA_REGISTROS
                    WHERE ID_MATERIA = ?
                      AND ACTIVO = 1
                    """,
                    id
            )) {

                throw new IllegalArgumentException(
                        "La materia tiene registros activos."
                );
            }
        }

        if ("distrito".equals(tipo)) {

            if (tieneRegistros(
                    conn,
                    """
                    SELECT COUNT(*)
                    FROM JUZGADOS
                    WHERE ID_DISTRITO = ?
                      AND ACTIVO = 1
                    """,
                    id
            )) {

                throw new IllegalArgumentException(
                        "No se puede desactivar el distrito "
                                + "porque tiene juzgados activos."
                );
            }
        }

        if ("juzgado".equals(tipo)) {

            if (tieneRegistros(
                    conn,
                    """
                    SELECT COUNT(*)
                    FROM USUARIOS
                    WHERE ID_JUZGADO = ?
                      AND ACTIVO = 1
                    """,
                    id
            )) {

                throw new IllegalArgumentException(
                        "El juzgado tiene usuarios activos."
                );
            }

            if (tieneRegistros(
                    conn,
                    """
                    SELECT COUNT(*)
                    FROM MESAS
                    WHERE ID_JUZGADO = ?
                      AND UPPER(TRIM(ESTADO))
                          IN ('ACTIVA', 'ACTIVO', 'DISPONIBLE')
                    """,
                    id
            )) {

                throw new IllegalArgumentException(
                        "El juzgado tiene mesas activas."
                );
            }

            if (tieneRegistros(
                    conn,
                    """
                    SELECT COUNT(*)
                    FROM OFICIALIA_REGISTROS
                    WHERE ID_JUZGADO = ?
                      AND ACTIVO = 1
                    """,
                    id
            )) {

                throw new IllegalArgumentException(
                        "El juzgado tiene registros activos."
                );
            }
        }
    }

    private void validarDistritoDeJuzgado(
            Connection conn,
            int idJuzgado
    ) throws SQLException {

        String sql = """
                SELECT ID_DISTRITO
                FROM JUZGADOS
                WHERE ID_JUZGADO = ?
                """;

        int idDistrito;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El juzgado no existe."
                    );
                }

                idDistrito =
                        rs.getInt("ID_DISTRITO");

                if (rs.wasNull()) {

                    throw new IllegalArgumentException(
                            "El juzgado no tiene distrito asignado."
                    );
                }
            }
        }

        validarDistritoActivo(
                conn,
                idDistrito
        );
    }

    private boolean tieneRegistros(
            Connection conn,
            String sql,
            int id
    ) throws SQLException {

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, id);

            try (ResultSet rs = ps.executeQuery()) {

                return rs.next()
                        && rs.getLong(1) > 0;
            }
        }
    }

    // =====================================================
    // VALIDACIONES AUXILIARES
    // =====================================================

    private String obligatorio(
            String texto,
            String campo,
            int longitudMaxima
    ) {

        String resultado = valor(texto);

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
            int longitudMaxima
    ) {

        if (texto != null
                && texto.length() > longitudMaxima) {

            throw new IllegalArgumentException(
                    campo + " supera la longitud permitida."
            );
        }
    }

    private int enteroRequerido(String texto) {

        try {

            int numero =
                    Integer.parseInt(valor(texto));

            if (numero <= 0) {

                throw new IllegalArgumentException(
                        "El identificador no es valido."
                );
            }

            return numero;

        } catch (NumberFormatException e) {

            throw new IllegalArgumentException(
                    "El identificador no es valido."
            );
        }
    }

    private Integer enteroOpcional(String texto) {

        if (valor(texto).isBlank()) {

            return null;
        }

        return enteroRequerido(texto);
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
