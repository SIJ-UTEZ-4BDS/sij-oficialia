
package mx.edu.utez.sij.dao.oficialia;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.model.oficialia.Demanda;
import mx.edu.utez.sij.model.oficialia.RevisionDuplicidad;
import mx.edu.utez.sij.model.oficialia.MesaOficialia;
import mx.edu.utez.sij.model.oficialia.ParteOficio;
import mx.edu.utez.sij.model.oficialia.HistorialCambio;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

import java.time.LocalDate;
import java.time.ZoneId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class OficioMesaDAO {

    private static final Gson GSON = new Gson();

    public OficioMesaDAO() throws SQLException {
        crearTablas();
    }

    // Oracle ya contiene las tablas compartidas.
    // Este metodo solamente comprueba su existencia.

    public void crearTablas() throws SQLException {

        String sql = """
                SELECT COUNT(*)
                FROM USER_TABLES
                WHERE TABLE_NAME IN (
                    'OFICIALIA_REGISTROS',
                    'OFICIALIA_EXPEDIENTES',
                    'MESAS',
                    'MATERIAS',
                    'JUZGADOS',
                    'USUARIOS',
                    'AUDITORIA'
                )
                """;

        try (Connection conn = ConexionOracle.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (!rs.next() || rs.getInt(1) != 7) {

                throw new SQLException(
                        "No se encontraron todas las tablas de Oficialia."
                );
            }
        }
    }

    // =====================================================
    // CONSULTAR MATERIAS
    // =====================================================

    public List<Map<String, Object>> consultarMaterias()
            throws SQLException {

        List<Map<String, Object>> materias =
                new ArrayList<>();

        String sql = """
                SELECT ID_MATERIA, NOMBRE
                FROM MATERIAS
                WHERE ACTIVO = 1
                ORDER BY NOMBRE
                """;

        try (Connection conn = ConexionOracle.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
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

                materias.add(materia);
            }
        }

        return materias;
    }

    // =====================================================
    // REGISTRAR DEMANDA Y EXPEDIENTE
    // =====================================================

    public Map<String, Object> registrarOficio(
            int idMateria,
            int idJuzgado,
            int idUsuario,
            String direccion,
            String descripcion,
            String partesJson,
            String nombrePromoventeBusqueda,
            String curpRfcPromoventeBusqueda,
            RevisionDuplicidad revision,
            int idMesa
    ) throws SQLException, CoincidenciasException {

        if (idMateria <= 0
                || idJuzgado <= 0
                || idUsuario <= 0
                || valor(direccion).isBlank()
                || valor(descripcion).isBlank()
                || valor(partesJson).isBlank()) {

            throw new IllegalArgumentException(
                    "Todos los campos obligatorios deben estar completos."
            );
        }

        JsonObject partes = parsearPartes(partesJson);

        validarMateriaPartes(partes, idMateria);

        ValidacionDatosOficialia.validarCaptura(
                partes,
                direccion,
                descripcion
        );

        boolean denunciaAnonima =
                partes.has("denunciaAnonima")
                        && partes.get("denunciaAnonima")
                        .isJsonPrimitive()
                        && partes.get("denunciaAnonima")
                        .getAsBoolean();

        ParteOficio promovente = leerParte(partes, "promovente", denunciaAnonima);
        ParteOficio demandado = leerParte(partes, "demandado", false);
        String nombrePromovente = promovente.nombreCompleto();
        String curpRfcPromovente = promovente.curpRfc();
        String nombreDemandado = demandado.nombreCompleto();
        String curpRfcDemandado = demandado.curpRfc();

        String tipoTramite = texto(partes, "tipoTramite");

        if (tipoTramite.isBlank()) {

            tipoTramite = denunciaAnonima
                    ? "DENUNCIA_ANONIMA"
                    : "DEMANDA";
        }

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                validarUsuarioJuzgado(
                        conn,
                        idUsuario,
                        idJuzgado
                );

                bloquearMateria(conn, idMateria);

                List<Map<String, Object>> coincidencias =
                        new DuplicidadOficioDAO()
                                .buscarCoincidencias(
                                        conn,
                                        nombrePromovente,
                                        curpRfcPromovente,
                                        nombreDemandado,
                                        curpRfcDemandado,
                                        idMateria,
                                        idJuzgado,
                                        descripcion
                                );

                if (!coincidencias.isEmpty() && (revision == null || !revision.autoriza(
                        idUsuario, idJuzgado, idMateria, nombrePromovente, curpRfcPromovente,
                        nombreDemandado, curpRfcDemandado, descripcion, coincidencias))) {

                    throw new CoincidenciasException(
                            coincidencias
                    );
                }

                if (idMesa <= 0) {
                    throw new IllegalArgumentException("Selecciona una mesa compatible.");
                }

                validarMesa(conn, idJuzgado, idMateria, idMesa);

                long idRegistro = insertarRegistro(
                        conn,
                        idUsuario,
                        idJuzgado,
                        idMateria,
                        tipoTramite,
                        direccion,
                        descripcion,
                        GSON.toJson(partes)
                );

                int anio = LocalDate.now(
                        ZoneId.of("America/Mexico_City")
                ).getYear();

                String folio = String.format(
                        Locale.ROOT,
                        "FOL-J%02d-%d-%06d",
                        idJuzgado,
                        anio,
                        idRegistro
                );

                actualizarFolio(
                        conn,
                        idRegistro,
                        idJuzgado,
                        folio
                );

                String numeroExpediente = String.format(
                        Locale.ROOT,
                        "EXP-J%02d-%d-%06d",
                        idJuzgado,
                        anio,
                        idRegistro
                );

                long idExpediente = insertarExpediente(
                        conn,
                        idRegistro,
                        numeroExpediente,
                        idMesa
                );

                registrarAuditoria(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        "registro",
                        "",
                        "REGISTRADO"
                );

                if (!coincidencias.isEmpty()) {

                    DuplicidadOficioDAO.registrarEvento(
                            conn,
                            idUsuario,
                            idJuzgado,
                            "DUPLICIDAD_ADMITIDA",
                            coincidencias,
                            folio,
                            idRegistro
                    );
                }

                String nombreMesa =
                        consultarNombreMesa(conn, idMesa);

                conn.commit();

                Map<String, Object> resultado =
                        new HashMap<>();

                resultado.put("ok", true);

                resultado.put(
                        "idRegistro",
                        idRegistro
                );

                resultado.put(
                        "idExpediente",
                        idExpediente
                );

                resultado.put("folio", folio);
                resultado.put("folioRecepcion", folio);

                resultado.put(
                        "numeroExpediente",
                        numeroExpediente
                );

                resultado.put("idMesa", idMesa);
                resultado.put("mesa", nombreMesa);
                resultado.put("idMateria", idMateria);
                resultado.put("idJuzgado", idJuzgado);

                resultado.put(
                        "mensaje",
                        "Expediente registrado correctamente."
                );

                return resultado;

            } catch (CoincidenciasException
                     | IllegalArgumentException e) {

                conn.rollback();
                throw e;

            } catch (Exception e) {

                conn.rollback();

                if (e instanceof SQLException sql) {
                    throw sql;
                }

                throw new SQLException(
                        "Error al registrar el expediente en Oracle.",
                        e
                );
            }
        }
    }

    private long insertarRegistro(
            Connection conn,
            int idUsuario,
            int idJuzgado,
            int idMateria,
            String tipoTramite,
            String direccion,
            String descripcion,
            String partesJson
    ) throws SQLException {

        String sql = """
                INSERT INTO OFICIALIA_REGISTROS (
                    ID_USUARIO,
                    ID_JUZGADO,
                    ID_MATERIA,
                    TIPO_TRAMITE,
                    DIRECCION_COMPLETA,
                    DESCRIPCION_HECHOS,
                    PARTES_JSON,
                    DENUNCIA_ANONIMA,
                    ESTATUS,
                    ACTIVO,
                    FECHA_REGISTRO
                )
                VALUES (
                    ?, ?, ?, ?, ?, ?, ?, ?,
                    'REGISTRADO',
                    1,
                    CURRENT_TIMESTAMP
                )
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(
                             sql,
                             new String[]{"ID_REGISTRO"}
                     )) {

            ps.setInt(1, idUsuario);
            ps.setInt(2, idJuzgado);
            ps.setInt(3, idMateria);
            ps.setString(4, tipoTramite);
            ps.setString(5, direccion.trim());
            ps.setString(6, descripcion.trim());
            ps.setString(7, partesJson);

            JsonObject datosPartes =
                    parsearPartes(partesJson);

            boolean anonima =
                    datosPartes.has("denunciaAnonima")
                    && datosPartes.get("denunciaAnonima")
                            .getAsBoolean();

            ps.setInt(8, anonima ? 1 : 0);

            if (ps.executeUpdate() != 1) {

                throw new SQLException(
                        "No se pudo registrar la demanda."
                );
            }

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (!rs.next()) {

                    throw new SQLException(
                            "No se obtuvo el identificador del registro."
                    );
                }

                return rs.getLong(1);
            }
        }
    }

    private void actualizarFolio(
            Connection conn,
            long idRegistro,
            int idJuzgado,
            String folio
    ) throws SQLException {

        String sql = """
                UPDATE OFICIALIA_REGISTROS
                SET FOLIO = ?
                WHERE ID_REGISTRO = ?
                  AND ID_JUZGADO = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, folio);
            ps.setLong(2, idRegistro);
            ps.setInt(3, idJuzgado);

            exigirActualizacion(
                    ps,
                    "No fue posible generar el folio."
            );
        }
    }

    private long insertarExpediente(
            Connection conn,
            long idRegistro,
            String numeroExpediente,
            int idMesa
    ) throws SQLException {

        String sql = """
                INSERT INTO OFICIALIA_EXPEDIENTES (
                    ID_REGISTRO,
                    NUMERO_EXPEDIENTE,
                    ID_MESA,
                    ESTATUS,
                    ACTIVO,
                    FECHA_RADICACION
                )
                VALUES (
                    ?, ?, ?,
                    'REGISTRADO',
                    1,
                    CURRENT_TIMESTAMP
                )
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(
                             sql,
                             new String[]{"ID_EXPEDIENTE"}
                     )) {

            ps.setLong(1, idRegistro);
            ps.setString(2, numeroExpediente);
            ps.setInt(3, idMesa);

            exigirActualizacion(
                    ps,
                    "No se pudo generar el expediente."
            );

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (!rs.next()) {

                    throw new SQLException(
                            "No se obtuvo el ID del expediente."
                    );
                }

                return rs.getLong(1);
            }
        }
    }

    // =====================================================
    // VALIDAR USUARIO Y JUZGADO
    // =====================================================

    private void validarUsuarioJuzgado(
            Connection conn,
            int idUsuario,
            int idJuzgado
    ) throws SQLException {

        String sql = """
                SELECT 1
                FROM USUARIOS u
                INNER JOIN JUZGADOS j
                    ON j.ID_JUZGADO = u.ID_JUZGADO
                WHERE u.ID_USUARIO = ?
                  AND u.ID_JUZGADO = ?
                  AND u.ACTIVO = 1
                  AND j.ACTIVO = 1
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);
            ps.setInt(2, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El usuario no pertenece a un juzgado activo."
                    );
                }
            }
        }
    }

    private void bloquearMateria(
            Connection conn,
            int idMateria
    ) throws SQLException {

        String sql = """
                SELECT ID_MATERIA
                FROM MATERIAS
                WHERE ID_MATERIA = ?
                  AND ACTIVO = 1
                FOR UPDATE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idMateria);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "La materia seleccionada no esta activa."
                    );
                }
            }
        }
    }

    // =====================================================
    // ASIGNACION DE MESAS
    // =====================================================

    private void validarMesa(
            Connection conn,
            int idJuzgado,
            int idMateria,
            int idMesa
    ) throws SQLException {

        String sql = """
                SELECT ID_MESA
                FROM MESAS
                WHERE ID_MESA = ?
                  AND ID_JUZGADO = ?
                  AND ID_MATERIA = ?
                  AND UPPER(TRIM(ESTADO))
                      IN ('ACTIVA', 'ACTIVO', 'DISPONIBLE')
                FOR UPDATE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idMesa);
            ps.setInt(2, idJuzgado);
            ps.setInt(3, idMateria);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "La mesa debe estar activa y pertenecer "
                                    + "al mismo juzgado y materia."
                    );
                }
            }
        }
    }

    private String consultarNombreMesa(
            Connection conn,
            int idMesa
    ) throws SQLException {

        String sql = """
                SELECT NOMBRE_MESA
                FROM MESAS
                WHERE ID_MESA = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idMesa);

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {

                    String nombre =
                            valor(rs.getString("NOMBRE_MESA"));

                    return nombre.isBlank()
                            ? "Mesa " + idMesa
                            : nombre;
                }

                return "";
            }
        }
    }

    public List<Map<String, Object>> consultarMesas(
            int idJuzgado,
            int idMateria
    ) throws SQLException {

        List<Map<String, Object>> mesas =
                new ArrayList<>();

        String sql = """
                SELECT m.ID_MESA,
                       m.NOMBRE_MESA,
                       m.ESTADO,
                       m.ID_JUZGADO,
                       m.ID_MATERIA,
                       (
                           SELECT COUNT(*)
                           FROM OFICIALIA_EXPEDIENTES e
                           WHERE e.ID_MESA = m.ID_MESA
                             AND e.ACTIVO = 1
                       ) AS CARGA_ACTUAL
                FROM MESAS m
                WHERE m.ID_JUZGADO = ?
                  AND m.ID_MATERIA = ?
                  AND UPPER(TRIM(m.ESTADO))
                      IN ('ACTIVA', 'ACTIVO', 'DISPONIBLE')
                ORDER BY CARGA_ACTUAL, m.ID_MESA
                """;

        try (Connection conn = ConexionOracle.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idJuzgado);
            ps.setInt(2, idMateria);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    int idMesa = rs.getInt("ID_MESA");

                    String nombre =
                            valor(rs.getString("NOMBRE_MESA"));

                    if (nombre.isBlank()) {
                        nombre = "Mesa " + idMesa;
                    }

                    Map<String, Object> mesa =
                            new HashMap<>();

                    MesaOficialia modelo = new MesaOficialia(idMesa, rs.getInt("ID_MATERIA"),
                            rs.getInt("ID_JUZGADO"), nombre, rs.getInt("CARGA_ACTUAL"), true);
                    mesa.put("idMesa", modelo.getIdMesa());
                    mesa.put("nombre", modelo.getNombreMesa());
                    mesa.put("nombreMesa", modelo.getNombreMesa());
                    mesa.put("disponible", modelo.isDisponible());

                    mesa.put(
                            "estado",
                            rs.getString("ESTADO")
                    );

                    mesa.put(
                            "idJuzgado",
                            rs.getInt("ID_JUZGADO")
                    );

                    mesa.put(
                            "idMateria",
                            rs.getInt("ID_MATERIA")
                    );

                    mesa.put(
                            "cargaActual",
                            rs.getInt("CARGA_ACTUAL")
                    );

                    mesas.add(mesa);
                }
            }
        }

        return mesas;
    }

    // =====================================================
    // CONSULTAR EXPEDIENTES
    // =====================================================

    public List<Map<String, Object>> consultarExpedientes(
            int idJuzgado,
            boolean incluirContacto
    ) throws SQLException {

        return consultarExpedientes(
                idJuzgado,
                incluirContacto,
                false
        );
    }

    public List<Map<String, Object>> consultarExpedientes(
            int idJuzgado,
            boolean incluirContacto,
            boolean incluirArchivados
    ) throws SQLException {

        try (Connection conn = ConexionOracle.getConnection()) {

            return consultarRegistros(
                    conn,
                    idJuzgado,
                    incluirContacto,
                    incluirArchivados
            );
        }
    }

    /** Todas las demandas del juzgado, incluso improcedentes y archivadas (si se autoriza). */
    public List<Demanda> consultarDemandas(int idJuzgado, boolean incluirArchivados) throws SQLException {
        List<Demanda> demandas = new ArrayList<>();
        String sql = """
                SELECT r.ID_REGISTRO, r.FOLIO, x.ID_EXPEDIENTE, x.NUMERO_EXPEDIENTE,
                       r.ID_MATERIA, m.NOMBRE AS MATERIA, r.ID_JUZGADO,
                       j.NOMBRE AS JUZGADO, x.ID_MESA, me.NOMBRE_MESA AS MESA,
                       r.ID_USUARIO, u.NOMBRE_COMPLETO AS CAPTURISTA,
                       r.TIPO_TRAMITE, r.FECHA_REGISTRO, x.FECHA_RADICACION,
                       COALESCE(x.ESTATUS, r.ESTATUS) AS ESTATUS,
                       CASE WHEN r.ACTIVO=1 AND NVL(x.ACTIVO,1)=1 THEN 1 ELSE 0 END AS ACTIVO,
                       r.DENUNCIA_ANONIMA, r.MOTIVO_IMPROCEDENCIA,
                       CASE WHEN UPPER(TRIM(COALESCE(x.ESTATUS,r.ESTATUS))) IN
                                  ('FINALIZADO','FINALIZADA','CONCLUIDO','CONCLUIDA')
                            THEN (SELECT MAX(a.FECHA_EVENTO) FROM AUDITORIA a
                                  WHERE a.MODULO='OFICIALIA_REGISTRO'
                                    AND a.ENTIDAD='OFICIALIA_REGISTROS'
                                    AND a.ID_REGISTRO_AFECTADO=TO_CHAR(r.ID_REGISTRO)
                                    AND JSON_VALUE(a.DETALLE, '$.campo')='estatus'
                                    AND UPPER(TRIM(JSON_VALUE(a.DETALLE, '$.valorNuevo')))=
                                        UPPER(TRIM(COALESCE(x.ESTATUS,r.ESTATUS))))
                       END AS FECHA_FINALIZACION
                FROM OFICIALIA_REGISTROS r
                LEFT JOIN OFICIALIA_EXPEDIENTES x ON x.ID_REGISTRO=r.ID_REGISTRO
                LEFT JOIN MATERIAS m ON m.ID_MATERIA=r.ID_MATERIA
                LEFT JOIN JUZGADOS j ON j.ID_JUZGADO=r.ID_JUZGADO
                LEFT JOIN MESAS me ON me.ID_MESA=x.ID_MESA
                LEFT JOIN USUARIOS u ON u.ID_USUARIO=r.ID_USUARIO
                WHERE r.ID_JUZGADO=? AND (?=1 OR (r.ACTIVO=1 AND NVL(x.ACTIVO,1)=1))
                ORDER BY r.FECHA_REGISTRO DESC NULLS LAST, r.ID_REGISTRO DESC
                """;
        try (Connection conn = ConexionOracle.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, idJuzgado);
            ps.setInt(2, incluirArchivados ? 1 : 0);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    demandas.add(new Demanda(rs.getLong("ID_REGISTRO"), rs.getString("FOLIO"),
                            numeroLong(rs,"ID_EXPEDIENTE"), rs.getString("NUMERO_EXPEDIENTE"),
                            rs.getInt("ID_MATERIA"), rs.getString("MATERIA"), rs.getInt("ID_JUZGADO"),
                            rs.getString("JUZGADO"), numeroInteger(rs,"ID_MESA"), rs.getString("MESA"),
                            rs.getInt("ID_USUARIO"), rs.getString("CAPTURISTA"), rs.getString("TIPO_TRAMITE"),
                            fecha(rs.getTimestamp("FECHA_REGISTRO")), fecha(rs.getTimestamp("FECHA_RADICACION")),
                            fecha(rs.getTimestamp("FECHA_FINALIZACION")), rs.getString("ESTATUS"), rs.getInt("ACTIVO")==1, rs.getInt("DENUNCIA_ANONIMA")==1,
                            rs.getString("MOTIVO_IMPROCEDENCIA")));
                }
            }
        }
        return demandas;
    }

    private List<Map<String, Object>> consultarRegistros(
            Connection conn,
            int idJuzgado,
            boolean incluirContacto,
            boolean incluirArchivados
    ) throws SQLException {

        List<Map<String, Object>> expedientes =
                new ArrayList<>();

        String sql = """
                SELECT
                    r.ID_REGISTRO,
                    r.FOLIO,
                    r.ID_USUARIO,
                    r.ID_JUZGADO,
                    r.ID_MATERIA,
                    r.TIPO_TRAMITE,
                    r.DIRECCION_COMPLETA,
                    r.DESCRIPCION_HECHOS,
                    r.PARTES_JSON,
                    r.FECHA_REGISTRO,
                    r.MOTIVO_IMPROCEDENCIA,
                    x.ID_EXPEDIENTE,
                    x.NUMERO_EXPEDIENTE,
                    x.ID_MESA,
                    x.FECHA_RADICACION,
                    COALESCE(x.ESTATUS, r.ESTATUS) AS ESTATUS,
                    CASE
                        WHEN r.ACTIVO = 1
                         AND NVL(x.ACTIVO, 1) = 1
                        THEN 1
                        ELSE 0
                    END AS ACTIVO,
                    m.NOMBRE AS MATERIA,
                    me.NOMBRE_MESA AS MESA,
                    j.NOMBRE AS JUZGADO,
                    u.NOMBRE_COMPLETO AS CAPTURISTA
                FROM OFICIALIA_REGISTROS r
                LEFT JOIN OFICIALIA_EXPEDIENTES x
                    ON x.ID_REGISTRO = r.ID_REGISTRO
                LEFT JOIN MATERIAS m
                    ON m.ID_MATERIA = r.ID_MATERIA
                LEFT JOIN MESAS me
                    ON me.ID_MESA = x.ID_MESA
                LEFT JOIN JUZGADOS j
                    ON j.ID_JUZGADO = r.ID_JUZGADO
                LEFT JOIN USUARIOS u
                    ON u.ID_USUARIO = r.ID_USUARIO
                WHERE r.ID_JUZGADO = ?
                  AND (
                      ? = 1
                      OR (
                          r.ACTIVO = 1
                          AND NVL(x.ACTIVO, 1) = 1
                      )
                  )
                ORDER BY r.FECHA_REGISTRO DESC NULLS LAST,
                         r.ID_REGISTRO DESC
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idJuzgado);
            ps.setInt(2, incluirArchivados ? 1 : 0);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    Map<String, Object> fila =
                            new HashMap<>();

                    Long idExpediente =
                            numeroLong(rs, "ID_EXPEDIENTE");

                    fila.put(
                            "tipo",
                            idExpediente == null
                                    ? "REGISTRO"
                                    : "EXPEDIENTE"
                    );

                    fila.put("fuente", "REGISTRO");

                    fila.put(
                            "idRegistro",
                            rs.getLong("ID_REGISTRO")
                    );

                    fila.put(
                            "idExpediente",
                            idExpediente
                    );

                    fila.put(
                            "folio",
                            rs.getString("FOLIO")
                    );

                    fila.put(
                            "folioRecepcion",
                            rs.getString("FOLIO")
                    );

                    fila.put(
                            "numeroExpediente",
                            rs.getString("NUMERO_EXPEDIENTE")
                    );

                    fila.put(
                            "idMateria",
                            numeroInteger(rs, "ID_MATERIA")
                    );

                    fila.put(
                            "materia",
                            rs.getString("MATERIA")
                    );

                    fila.put(
                            "idJuzgado",
                            numeroInteger(rs, "ID_JUZGADO")
                    );

                    fila.put(
                            "juzgado",
                            rs.getString("JUZGADO")
                    );

                    Integer idMesa =
                            numeroInteger(rs, "ID_MESA");

                    fila.put("idMesa", idMesa);

                    String mesa = valor(rs.getString("MESA"));

                    if (mesa.isBlank() && idMesa != null) {
                        mesa = "Mesa " + idMesa;
                    }

                    fila.put("mesa", mesa);

                    fila.put(
                            "idCapturista",
                            numeroInteger(rs, "ID_USUARIO")
                    );

                    fila.put(
                            "capturista",
                            rs.getString("CAPTURISTA")
                    );

                    fila.put(
                            "direccion",
                            rs.getString("DIRECCION_COMPLETA")
                    );

                    fila.put(
                            "descripcion",
                            rs.getString("DESCRIPCION_HECHOS")
                    );

                    String partesJson =
                            rs.getString("PARTES_JSON");

                    String partesVisibles =
                            incluirContacto
                                    ? partesJson
                                    : ocultarContacto(partesJson);

                    fila.put("partesJson", partesVisibles);

                    fila.put("partes", partesVisibles);

                    fila.put(
                            "tipoTramite",
                            rs.getString("TIPO_TRAMITE")
                    );

                    fila.put(
                            "motivoImprocedencia",
                            rs.getString("MOTIVO_IMPROCEDENCIA")
                    );

                    fila.put(
                            "fecha",
                            fecha(rs.getTimestamp("FECHA_REGISTRO"))
                    );

                    fila.put(
                            "fechaRecepcion",
                            fecha(rs.getTimestamp("FECHA_REGISTRO"))
                    );

                    fila.put(
                            "fechaRadicacion",
                            fecha(rs.getTimestamp("FECHA_RADICACION"))
                    );

                    fila.put(
                            "estatus",
                            rs.getString("ESTATUS")
                    );

                    fila.put(
                            "activo",
                            rs.getInt("ACTIVO") == 1
                    );

                    expedientes.add(fila);
                }
            }
        }

        Map<String, Integer> admitidos =
                DuplicidadOficioDAO
                        .consultarRegistrosAdmitidos(
                                conn,
                                idJuzgado
                        );

        for (Map<String, Object> expediente : expedientes) {

            expediente.put(
                    "cantidadSimilitudes",
                    admitidos.getOrDefault(
                            String.valueOf(
                                    expediente.get("folio")
                            ),
                            0
                    )
            );
        }

        return expedientes;
    }

    // =====================================================
    // CONSULTA PARA SUPER ADMINISTRADOR
    // =====================================================

    public List<Map<String, Object>>
    consultarExpedientesSuperAdmin(
            int idJuzgado
    ) throws SQLException {

        return consultarExpedientes(
                idJuzgado,
                false,
                true
        );
    }

    // =====================================================
    // BANDEJA DEL CAPTURISTA
    // =====================================================

    public List<Map<String, Object>>
    consultarBandejaCapturista(
            int idJuzgado
    ) throws SQLException {

        List<Map<String, Object>> expedientes =
                consultarExpedientes(
                        idJuzgado,
                        false,
                        false
                );

        List<Map<String, Object>> bandeja =
                new ArrayList<>();

        for (Map<String, Object> expediente : expedientes) {

            if (expediente.get("idExpediente") == null) {
                continue;
            }

            Map<String, Object> fila =
                    new HashMap<>();

            String[] campos = {
                    "fuente",
                    "idRegistro",
                    "idExpediente",
                    "folio",
                    "folioRecepcion",
                    "numeroExpediente",
                    "materia",
                    "idMateria",
                    "mesa",
                    "idMesa",
                    "fecha",
                    "estatus"
            };

            for (String campo : campos) {

                fila.put(
                        campo,
                        expediente.get(campo)
                );
            }

            bandeja.add(fila);
        }

        return bandeja;
    }

    // =====================================================
    // CONSULTAR CONTACTO Y DOMICILIO
    // =====================================================

    public Map<String, Object> consultarContactoDomicilio(
            int idJuzgado,
            long idRegistro
    ) throws SQLException {

        String sql = """
                SELECT PARTES_JSON
                FROM OFICIALIA_REGISTROS
                WHERE ID_REGISTRO = ?
                  AND ID_JUZGADO = ?
                  AND ACTIVO = 1
                """;

        try (Connection conn = ConexionOracle.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, idRegistro);
            ps.setInt(2, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {
                    return null;
                }

                JsonObject partes =
                        parsearPartes(
                                rs.getString("PARTES_JSON")
                        );

                JsonObject promovente =
                        objeto(partes, "promovente");

                JsonObject contacto =
                        objeto(promovente, "contacto");

                JsonObject direccion =
                        objeto(partes, "direccionComponentes");

                Map<String, Object> datos =
                        new HashMap<>();

                datos.put(
                        "telefono",
                        texto(contacto, "telefono")
                );

                datos.put(
                        "correoElectronico",
                        texto(contacto, "correoElectronico")
                );

                datos.put(
                        "direccionComponentes",
                        direccion.deepCopy()
                );

                return datos;
            }
        }
    }

    // =====================================================
    // ACTUALIZAR CONTACTO Y DOMICILIO
    // =====================================================

    public void actualizarContactoDomicilio(
            int idJuzgado,
            int idUsuario,
            long idRegistro,
            String telefono,
            String correo,
            String direccionComponentesJson
    ) throws SQLException {

        if (idRegistro <= 0) {

            throw new IllegalArgumentException(
                    "El expediente no es valido."
            );
        }

        JsonObject componentes =
                parsearPartes(direccionComponentesJson);

        String direccion =
                formatearDireccion(componentes);

        String telefonoNormalizado =
                ValidacionDatosOficialia
                        .normalizarTelefono(telefono);

        String correoNormalizado =
                valor(correo)
                        .toLowerCase(Locale.ROOT);

        if ((!valor(telefono).isBlank()
                && telefonoNormalizado.isBlank())

                || (!correoNormalizado.isBlank()
                && !ValidacionDatosOficialia
                .correoValido(correoNormalizado))

                || (telefonoNormalizado.isBlank()
                && correoNormalizado.isBlank())) {

            throw new IllegalArgumentException(
                    "Proporciona un telefono o correo valido."
            );
        }

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                String sql = """
                        SELECT DIRECCION_COMPLETA,
                               DESCRIPCION_HECHOS,
                               PARTES_JSON
                        FROM OFICIALIA_REGISTROS
                        WHERE ID_REGISTRO = ?
                          AND ID_JUZGADO = ?
                          AND ACTIVO = 1
                        FOR UPDATE
                        """;

                String direccionAnterior;

                String descripcion;

                JsonObject partesAnteriores;

                try (PreparedStatement ps =
                             conn.prepareStatement(sql)) {

                    ps.setLong(1, idRegistro);
                    ps.setInt(2, idJuzgado);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (!rs.next()) {

                            throw new IllegalArgumentException(
                                    "El registro no existe en su juzgado."
                            );
                        }

                        direccionAnterior =
                                rs.getString(
                                        "DIRECCION_COMPLETA"
                                );

                        descripcion =
                                rs.getString(
                                        "DESCRIPCION_HECHOS"
                                );

                        partesAnteriores =
                                parsearPartes(
                                        rs.getString("PARTES_JSON")
                                );
                    }
                }

                if (partesAnteriores.has("denunciaAnonima")
                        && partesAnteriores
                        .get("denunciaAnonima")
                        .getAsBoolean()) {

                    throw new IllegalArgumentException(
                            "No se puede agregar contacto a un registro anonimo."
                    );
                }

                JsonObject partes =
                        partesAnteriores.deepCopy();

                JsonObject promovente =
                        objeto(partes, "promovente");

                JsonObject contacto =
                        objeto(promovente, "contacto");

                contacto.addProperty(
                        "telefono",
                        telefonoNormalizado
                );

                contacto.addProperty(
                        "correoElectronico",
                        correoNormalizado
                );

                partes.add(
                        "direccionComponentes",
                        componentes
                );

                ValidacionDatosOficialia.validarCaptura(
                        partes,
                        direccion,
                        descripcion
                );

                String update = """
                        UPDATE OFICIALIA_REGISTROS
                        SET DIRECCION_COMPLETA = ?,
                            PARTES_JSON = ?
                        WHERE ID_REGISTRO = ?
                          AND ID_JUZGADO = ?
                          AND ACTIVO = 1
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(update)) {

                    ps.setString(1, direccion);
                    ps.setString(2, GSON.toJson(partes));
                    ps.setLong(3, idRegistro);
                    ps.setInt(4, idJuzgado);

                    exigirActualizacion(
                            ps,
                            "No se pudo actualizar el contacto."
                    );
                }

                JsonObject contactoAnterior =
                        objeto(
                                objeto(
                                        partesAnteriores,
                                        "promovente"
                                ),
                                "contacto"
                        );

                registrarAuditoria(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        "telefono",
                        texto(contactoAnterior, "telefono"),
                        telefonoNormalizado
                );

                registrarAuditoria(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        "correoElectronico",
                        texto(
                                contactoAnterior,
                                "correoElectronico"
                        ),
                        correoNormalizado
                );

                registrarAuditoria(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        "direccion",
                        direccionAnterior,
                        direccion
                );

                auditarComponentesDireccion(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        objeto(
                                partesAnteriores,
                                "direccionComponentes"
                        ),
                        componentes
                );

                conn.commit();

            } catch (SQLException | RuntimeException e) {

                conn.rollback();
                throw e;
            }
        }
    }

    // =====================================================
    // EDITAR EXPEDIENTE DESDE ADMINISTRACION
    // =====================================================

    public void actualizarExpedienteAdmin(
            int idJuzgado,
            int idUsuario,
            String fuente,
            long id,
            int idMateria,
            int idMesa,
            String estatus,
            String direccion,
            String descripcion,
            String partesJson,
            String partesResumen,
            String tipoParte
    ) throws SQLException {

        if (id <= 0
                || idMateria <= 0
                || idMesa <= 0
                || valor(estatus).isBlank()
                || !estatus.trim().matches(
                "(?U)[\\p{L}\\p{M}0-9 _-]{1,40}"
        )) {

            throw new IllegalArgumentException(
                    "Revisa la materia, mesa y estatus del expediente."
            );
        }

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                bloquearMateria(conn, idMateria);

                validarMesa(
                        conn,
                        idJuzgado,
                        idMateria,
                        idMesa
                );

                long idRegistro =
                        resolverIdRegistro(
                                conn,
                                idJuzgado,
                                fuente,
                                id
                        );

                actualizarRegistro(
                        conn,
                        idJuzgado,
                        idUsuario,
                        idRegistro,
                        idMateria,
                        idMesa,
                        estatus,
                        direccion,
                        descripcion,
                        partesJson
                );

                conn.commit();

            } catch (SQLException | RuntimeException e) {

                conn.rollback();
                throw e;
            }
        }
    }

    private void actualizarRegistro(
            Connection conn,
            int idJuzgado,
            int idUsuario,
            long idRegistro,
            int idMateria,
            int idMesa,
            String estatus,
            String direccion,
            String descripcion,
            String partesJson
    ) throws SQLException {

        JsonObject partes =
                parsearPartes(partesJson);

        validarMateriaPartes(partes, idMateria);

        ValidacionDatosOficialia.validarCaptura(
                partes,
                direccion,
                descripcion
        );

        String consulta = """
                SELECT ID_MATERIA,
                       ESTATUS,
                       DIRECCION_COMPLETA,
                       DESCRIPCION_HECHOS,
                       PARTES_JSON
                FROM OFICIALIA_REGISTROS
                WHERE ID_REGISTRO = ?
                  AND ID_JUZGADO = ?
                  AND ACTIVO = 1
                FOR UPDATE
                """;

        int materiaAnterior;

        String estatusAnterior;

        String direccionAnterior;

        String descripcionAnterior;

        String partesAnteriores;

        try (PreparedStatement ps =
                     conn.prepareStatement(consulta)) {

            ps.setLong(1, idRegistro);
            ps.setInt(2, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El registro no existe o esta archivado."
                    );
                }

                materiaAnterior =
                        rs.getInt("ID_MATERIA");

                estatusAnterior =
                        rs.getString("ESTATUS");

                direccionAnterior =
                        rs.getString("DIRECCION_COMPLETA");

                descripcionAnterior =
                        rs.getString("DESCRIPCION_HECHOS");

                partesAnteriores =
                        rs.getString("PARTES_JSON");
            }
        }

        Integer mesaAnterior;

        String sqlMesa = """
                SELECT ID_MESA
                FROM OFICIALIA_EXPEDIENTES
                WHERE ID_REGISTRO = ?
                  AND ACTIVO = 1
                FOR UPDATE
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sqlMesa)) {

            ps.setLong(1, idRegistro);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El registro no tiene un expediente activo."
                    );
                }

                mesaAnterior =
                        numeroInteger(rs, "ID_MESA");
            }
        }

        String updateRegistro = """
                UPDATE OFICIALIA_REGISTROS
                SET ID_MATERIA = ?,
                    ESTATUS = ?,
                    DIRECCION_COMPLETA = ?,
                    DESCRIPCION_HECHOS = ?,
                    PARTES_JSON = ?
                WHERE ID_REGISTRO = ?
                  AND ID_JUZGADO = ?
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(updateRegistro)) {

            ps.setInt(1, idMateria);
            ps.setString(2, estatus.trim());
            ps.setString(3, direccion.trim());
            ps.setString(4, descripcion.trim());
            ps.setString(5, GSON.toJson(partes));
            ps.setLong(6, idRegistro);
            ps.setInt(7, idJuzgado);

            exigirActualizacion(
                    ps,
                    "No se pudo actualizar el registro."
            );
        }

        String updateExpediente = """
                UPDATE OFICIALIA_EXPEDIENTES
                SET ID_MESA = ?,
                    ESTATUS = ?
                WHERE ID_REGISTRO = ?
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(updateExpediente)) {

            ps.setInt(1, idMesa);
            ps.setString(2, estatus.trim());
            ps.setLong(3, idRegistro);

            exigirActualizacion(
                    ps,
                    "No se pudo actualizar el expediente."
            );
        }

        registrarAuditoria(
                conn, idRegistro, idUsuario,
                "OFICIALIA_REGISTRO", "materia",
                String.valueOf(materiaAnterior),
                String.valueOf(idMateria)
        );

        registrarAuditoria(
                conn, idRegistro, idUsuario,
                "OFICIALIA_REGISTRO", "mesa",
                String.valueOf(mesaAnterior),
                String.valueOf(idMesa)
        );

        registrarAuditoria(
                conn, idRegistro, idUsuario,
                "OFICIALIA_REGISTRO", "estatus",
                estatusAnterior,
                estatus.trim()
        );

        registrarAuditoria(
                conn, idRegistro, idUsuario,
                "OFICIALIA_REGISTRO", "direccion",
                direccionAnterior,
                direccion.trim()
        );

        registrarAuditoria(
                conn, idRegistro, idUsuario,
                "OFICIALIA_REGISTRO", "descripcion",
                descripcionAnterior,
                descripcion.trim()
        );

        registrarAuditoria(
                conn, idRegistro, idUsuario,
                "OFICIALIA_REGISTRO", "partes",
                partesAnteriores,
                GSON.toJson(partes)
        );
    }

    // =====================================================
    // IDENTIFICAR REGISTRO DESDE EL EXPEDIENTE
    // =====================================================

    private long resolverIdRegistro(
            Connection conn,
            int idJuzgado,
            String fuente,
            long id
    ) throws SQLException {

        String sql;

        if ("REGISTRO".equals(fuente)) {

            sql = """
                    SELECT ID_REGISTRO
                    FROM OFICIALIA_REGISTROS
                    WHERE ID_REGISTRO = ?
                      AND ID_JUZGADO = ?
                    """;

        } else if ("LEGADO".equals(fuente)
                || "EXPEDIENTE".equals(fuente)) {

            sql = """
                    SELECT r.ID_REGISTRO
                    FROM OFICIALIA_REGISTROS r
                    INNER JOIN OFICIALIA_EXPEDIENTES e
                        ON e.ID_REGISTRO = r.ID_REGISTRO
                    WHERE e.ID_EXPEDIENTE = ?
                      AND r.ID_JUZGADO = ?
                    """;

        } else {

            throw new IllegalArgumentException(
                    "La fuente del expediente no es valida."
            );
        }

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            ps.setInt(2, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new IllegalArgumentException(
                            "El expediente no pertenece a su juzgado."
                    );
                }

                return rs.getLong("ID_REGISTRO");
            }
        }
    }

    // =====================================================
    // BAJA LOGICA
    // =====================================================

    public void archivarExpedienteAdmin(
            int idJuzgado,
            int idUsuario,
            String fuente,
            long id
    ) throws SQLException {

        cambiarEstadoArchivo(
                idJuzgado,
                idUsuario,
                fuente,
                id,
                false
        );
    }

    public void desarchivarExpedienteAdmin(
            int idJuzgado,
            int idUsuario,
            String fuente,
            long id
    ) throws SQLException {

        cambiarEstadoArchivo(
                idJuzgado,
                idUsuario,
                fuente,
                id,
                true
        );
    }

    private void cambiarEstadoArchivo(
            int idJuzgado,
            int idUsuario,
            String fuente,
            long id,
            boolean activar
    ) throws SQLException {

        if (id <= 0) {

            throw new IllegalArgumentException(
                    "El expediente no es valido."
            );
        }

        int nuevoEstado = activar ? 1 : 0;

        int estadoAnterior = activar ? 0 : 1;

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                long idRegistro =
                        resolverIdRegistro(
                                conn,
                                idJuzgado,
                                fuente,
                                id
                        );

                String seleccionar = """
                        SELECT ID_MATERIA
                        FROM OFICIALIA_REGISTROS
                        WHERE ID_REGISTRO = ?
                          AND ID_JUZGADO = ?
                          AND ACTIVO = ?
                        FOR UPDATE
                        """;

                int idMateria;

                try (PreparedStatement ps =
                             conn.prepareStatement(seleccionar)) {

                    ps.setLong(1, idRegistro);
                    ps.setInt(2, idJuzgado);
                    ps.setInt(3, estadoAnterior);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (!rs.next()) {

                            throw new IllegalArgumentException(
                                    "El registro no tiene el estado requerido."
                            );
                        }

                        idMateria =
                                rs.getInt("ID_MATERIA");
                    }
                }

                Integer idMesa = null;

                String sqlExpediente = """
                        SELECT ID_MESA
                        FROM OFICIALIA_EXPEDIENTES
                        WHERE ID_REGISTRO = ?
                        FOR UPDATE
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(sqlExpediente)) {

                    ps.setLong(1, idRegistro);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (rs.next()) {

                            idMesa =
                                    numeroInteger(
                                            rs,
                                            "ID_MESA"
                                    );
                        }
                    }
                }

                if (activar && idMesa != null) {

                    validarMesa(
                            conn,
                            idJuzgado,
                            idMateria,
                            idMesa
                    );
                }

                String sql = """
                        UPDATE OFICIALIA_REGISTROS
                        SET ACTIVO = ?
                        WHERE ID_REGISTRO = ?
                          AND ID_JUZGADO = ?
                          AND ACTIVO = ?
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(sql)) {

                    ps.setInt(1, nuevoEstado);
                    ps.setLong(2, idRegistro);
                    ps.setInt(3, idJuzgado);
                    ps.setInt(4, estadoAnterior);

                    exigirActualizacion(
                            ps,
                            "No se pudo modificar el estado del registro."
                    );
                }

                String updateExpediente = """
                        UPDATE OFICIALIA_EXPEDIENTES
                        SET ACTIVO = ?
                        WHERE ID_REGISTRO = ?
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(updateExpediente)) {

                    ps.setInt(1, nuevoEstado);
                    ps.setLong(2, idRegistro);

                    ps.executeUpdate();
                }

                registrarAuditoria(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        "archivo",
                        activar ? "archivado" : "activo",
                        activar ? "activo" : "archivado"
                );

                conn.commit();

            } catch (SQLException | RuntimeException e) {

                conn.rollback();
                throw e;
            }
        }
    }

    // =====================================================
    // AUDITORIA DE CAMBIOS
    // =====================================================

    public List<Map<String, Object>> consultarAuditoria(
            int idJuzgado
    ) throws SQLException {

        List<Map<String, Object>> eventos =
                new ArrayList<>();

        String sql = """
                SELECT
                    a.ID_AUDITORIA,
                    a.MODULO,
                    a.ACCION,
                    a.DETALLE,
                    a.FECHA_EVENTO,
                    u.NOMBRE_COMPLETO AS RESPONSABLE,
                    r.FOLIO
                FROM AUDITORIA a
                INNER JOIN OFICIALIA_REGISTROS r
                    ON a.ID_REGISTRO_AFECTADO =
                       TO_CHAR(r.ID_REGISTRO)
                LEFT JOIN USUARIOS u
                    ON u.ID_USUARIO = a.ID_USUARIO
                WHERE r.ID_JUZGADO = ?
                  AND a.MODULO = 'OFICIALIA_REGISTRO'
                  AND a.ENTIDAD = 'OFICIALIA_REGISTROS'
                ORDER BY a.FECHA_EVENTO DESC,
                         a.ID_AUDITORIA DESC
                """;

        try (Connection conn = ConexionOracle.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idJuzgado);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    JsonObject detalle =
                            leerDetalleAuditoria(
                                    rs.getString("DETALLE")
                            );

                    HistorialCambio cambio = new HistorialCambio(rs.getLong("ID_AUDITORIA"),
                            rs.getString("FOLIO"), rs.getString("MODULO"), rs.getString("ACCION"),
                            texto(detalle, "campo"), texto(detalle, "valorAnterior"), texto(detalle, "valorNuevo"),
                            fecha(rs.getTimestamp("FECHA_EVENTO")), rs.getString("RESPONSABLE"));
                    Map<String, Object> evento = new HashMap<>();
                    evento.put("idAuditoria", cambio.idAuditoria());
                    evento.put("folio", cambio.folio());
                    evento.put("fuente", cambio.fuente());
                    evento.put("accion", cambio.accion());
                    evento.put("campo", cambio.campo());
                    evento.put("valorAnterior", cambio.valorAnterior());
                    evento.put("valorNuevo", cambio.valorNuevo());
                    evento.put("fecha", cambio.fecha());
                    evento.put("responsable", cambio.responsable());
                    eventos.add(evento);
                }
            }
        }

        return eventos;
    }

    private void registrarAuditoria(
            Connection conn,
            long id,
            int idUsuario,
            String modulo,
            String campo,
            String anterior,
            String nuevo
    ) throws SQLException {

        String valorAnterior =
                anterior == null ? "" : anterior;

        String valorNuevo =
                nuevo == null ? "" : nuevo;

        if (Objects.equals(
                valorAnterior,
                valorNuevo
        )) {

            return;
        }

        JsonObject detalle = new JsonObject();

        detalle.addProperty("campo", campo);

        detalle.addProperty(
                "valorAnterior",
                valorAnterior
        );

        detalle.addProperty(
                "valorNuevo",
                valorNuevo
        );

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
                    ?, ?,
                    'OFICIALIA_REGISTROS',
                    ?, ?, ?,
                    CURRENT_TIMESTAMP
                )
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);
            ps.setString(2, modulo);
            ps.setString(3, String.valueOf(id));

            String accion = switch (campo) {

                case "registro" -> "REGISTRO";

                case "archivo" -> "activo".equals(nuevo)
                        ? "REACTIVAR"
                        : "ARCHIVAR";

                default -> "ACTUALIZAR";
            };

            ps.setString(4, accion);

            ps.setString(
                    5,
                    GSON.toJson(detalle)
            );

            exigirActualizacion(
                    ps,
                    "No se pudo guardar la auditoria."
            );
        }
    }

    private void auditarComponentesDireccion(
            Connection conn,
            long id,
            int idUsuario,
            String modulo,
            JsonObject anterior,
            JsonObject nuevo
    ) throws SQLException {

        String[] campos = {
                "calle",
                "numeroExterior",
                "numeroInterior",
                "colonia",
                "municipio",
                "estado",
                "codigoPostal"
        };

        for (String campo : campos) {

            registrarAuditoria(
                    conn,
                    id,
                    idUsuario,
                    modulo,
                    "direccion." + campo,
                    texto(anterior, campo),
                    texto(nuevo, campo)
            );
        }
    }

    private JsonObject leerDetalleAuditoria(
            String json
    ) {

        if (valor(json).isBlank()) {

            return new JsonObject();
        }

        try {

            JsonElement elemento =
                    JsonParser.parseString(json);

            if (elemento.isJsonObject()) {

                return elemento.getAsJsonObject();
            }

        } catch (JsonParseException ignored) {
        }

        return new JsonObject();
    }

    // =====================================================
    // RESUMEN DEL PANEL PRINCIPAL
    // =====================================================

    public Map<String, Object> consultarResumen(
            int idJuzgado
    ) throws SQLException {

        Map<String, Object> resumen =
                new HashMap<>();

        String sql = """
                SELECT
                    COUNT(*) AS REGISTRADAS,
                    COUNT(
                        CASE
                            WHEN x.ID_MESA IS NULL
                            THEN 1
                        END
                    ) AS PENDIENTES,
                    COUNT(x.ID_MESA) AS ASIGNADAS,
                    COUNT(
                        CASE
                            WHEN UPPER(
                                TRIM(
                                    COALESCE(
                                        x.ESTATUS,
                                        r.ESTATUS
                                    )
                                )
                            ) IN (
                                'EN REVISION',
                                'EN REVISIÓN',
                                'EN_REVISION',
                                'EN_REVISIÓN'
                            )
                            THEN 1
                        END
                    ) AS EN_REVISION
                FROM OFICIALIA_REGISTROS r
                LEFT JOIN OFICIALIA_EXPEDIENTES x
                    ON x.ID_REGISTRO = r.ID_REGISTRO
                   AND x.ACTIVO = 1
                WHERE r.ID_JUZGADO = ?
                  AND r.ACTIVO = 1
                """;

        try (Connection conn = ConexionOracle.getConnection()) {

            try (PreparedStatement ps =
                         conn.prepareStatement(sql)) {

                ps.setInt(1, idJuzgado);

                try (ResultSet rs = ps.executeQuery()) {

                    if (rs.next()) {

                        resumen.put(
                                "registradas",
                                rs.getLong("REGISTRADAS")
                        );

                        resumen.put(
                                "pendientes",
                                rs.getLong("PENDIENTES")
                        );

                        resumen.put(
                                "asignadas",
                                rs.getLong("ASIGNADAS")
                        );

                        resumen.put(
                                "enRevision",
                                rs.getLong("EN_REVISION")
                        );
                    }
                }
            }

            String sqlDuplicidades = """
                    SELECT COUNT(*) AS TOTAL
                    FROM AUDITORIA
                    WHERE MODULO = ?
                      AND ENTIDAD = 'OFICIALIA_REGISTROS'
                      AND ACCION IN (
                          'DUPLICIDAD_CANCELADA',
                          'DUPLICIDAD_CONTINUAR',
                          'DUPLICIDAD_ADMITIDA'
                      )
                    """;

            try (PreparedStatement ps =
                         conn.prepareStatement(sqlDuplicidades)) {

                ps.setString(
                        1,
                        "OFICIALIA_JUZGADO_" + idJuzgado
                );

                try (ResultSet rs = ps.executeQuery()) {

                    resumen.put(
                            "duplicidades",
                            rs.next()
                                    ? rs.getLong("TOTAL")
                                    : 0
                    );
                }
            }
        }

        return resumen;
    }

    // =====================================================
    // HISTORIAL DE EXPEDIENTES Y DUPLICIDADES
    // =====================================================

    public Map<String, Object> consultarHistorial(
            int idJuzgado
    ) throws SQLException {

        try (Connection conn = ConexionOracle.getConnection()) {

            List<Map<String, Object>> expedientes =
                    consultarRegistros(
                            conn,
                            idJuzgado,
                            true,
                            true
                    );

            List<Map<String, Object>> intentos =
                    DuplicidadOficioDAO.consultarIntentos(
                            conn,
                            idJuzgado
                    );

            Map<String, Object> historial =
                    new HashMap<>();

            historial.put(
                    "expedientes",
                    expedientes
            );

            historial.put(
                    "intentosDuplicidad",
                    intentos
            );

            return historial;
        }
    }

    // =====================================================
    // VALIDACIONES Y METODOS AUXILIARES
    // =====================================================

    private void validarMateriaPartes(
            JsonObject partes,
            int idMateria
    ) {

        JsonElement materia =
                partes.get("idMateria");

        try {

            if (materia == null
                    || !materia.isJsonPrimitive()
                    || materia.getAsInt() != idMateria) {

                throw new IllegalArgumentException(
                        "La materia no coincide con los datos del expediente."
                );
            }

        } catch (NumberFormatException e) {

            throw new IllegalArgumentException(
                    "La materia no es valida.",
                    e
            );
        }
    }

    private String ocultarContacto(
            String partesJson
    ) throws SQLException {

        if (partesJson == null
                || partesJson.isBlank()) {

            return partesJson;
        }

        try {

            JsonElement elemento =
                    JsonParser.parseString(partesJson);

            if (!elemento.isJsonObject()) {

                return "";
            }

            JsonObject partes =
                    elemento.getAsJsonObject().deepCopy();

            String[] nombres = {
                    "promovente",
                    "demandado"
            };

            for (String nombre : nombres) {

                JsonElement parte = partes.get(nombre);

                if (parte != null
                        && parte.isJsonObject()) {

                    JsonObject datos =
                            parte.getAsJsonObject();

                    datos.remove("contacto");
                    datos.remove("telefono");
                    datos.remove("correo");
                    datos.remove("email");
                    datos.remove("correoElectronico");
                    datos.remove("telefonoContacto");
                }
            }

            return GSON.toJson(partes);

        } catch (JsonParseException e) {

            throw new SQLException(
                    "No se pudieron proteger los datos de contacto.",
                    e
            );
        }
    }

    private String formatearDireccion(
            JsonObject direccion
    ) {

        StringBuilder resultado =
                new StringBuilder();

        agregarDireccion(
                resultado,
                "Calle",
                texto(direccion, "calle")
        );

        agregarDireccion(
                resultado,
                "No. exterior",
                texto(direccion, "numeroExterior")
        );

        agregarDireccion(
                resultado,
                "Interior",
                texto(direccion, "numeroInterior")
        );

        agregarDireccion(
                resultado,
                "Colonia",
                texto(direccion, "colonia")
        );

        agregarDireccion(
                resultado,
                "Municipio",
                texto(direccion, "municipio")
        );

        agregarDireccion(
                resultado,
                "Estado",
                texto(direccion, "estado")
        );

        agregarDireccion(
                resultado,
                "C.P.",
                texto(direccion, "codigoPostal")
        );

        return resultado.toString();
    }

    private void agregarDireccion(
            StringBuilder destino,
            String etiqueta,
            String valor
    ) {

        if (valor == null
                || valor.isBlank()) {

            return;
        }

        if (!destino.isEmpty()) {

            destino.append(", ");
        }

        destino.append(etiqueta)
                .append(' ')
                .append(valor.trim());
    }

    private JsonObject objeto(
            JsonObject padre,
            String campo
    ) {

        JsonElement elemento =
                padre.get(campo);

        if (elemento != null
                && elemento.isJsonObject()) {

            return elemento.getAsJsonObject();
        }

        JsonObject nuevo =
                new JsonObject();

        padre.add(campo, nuevo);

        return nuevo;
    }

    private JsonObject parsearPartes(
            String partesJson
    ) {

        if (valor(partesJson).isBlank()) {

            throw new IllegalArgumentException(
                    "Los datos de las partes estan vacios."
            );
        }

        try {

            JsonElement elemento =
                    JsonParser.parseString(partesJson);

            if (elemento.isJsonObject()) {

                return elemento.getAsJsonObject();
            }

        } catch (JsonParseException e) {

            throw new IllegalArgumentException(
                    "Los datos de las partes no tienen un formato valido.",
                    e
            );
        }

        throw new IllegalArgumentException(
                "Los datos de las partes no tienen un formato valido."
        );
    }

    private ParteOficio leerParte(JsonObject partes, String clave, boolean anonimo) {
        String rolParte = "promovente".equals(clave) ? "DEMANDANTE" : "DEMANDADO";
        if (anonimo) return new ParteOficio("", "", "", "", "", "", rolParte, true);
        JsonElement elemento = partes.get(clave);
        JsonObject dato = elemento != null && elemento.isJsonObject()
                ? elemento.getAsJsonObject() : new JsonObject();
        JsonElement contactoElemento = dato.get("contacto");
        JsonObject contacto = contactoElemento != null && contactoElemento.isJsonObject()
                ? contactoElemento.getAsJsonObject() : dato;
        return new ParteOficio(texto(dato, "nombreCompleto"), texto(dato, "curpRfc"),
                texto(dato, "tipoPersona"), texto(contacto, "telefono"),
                texto(contacto, "correoElectronico"), texto(dato, "domicilio"), rolParte, false);
    }

    private String textoParte(
            JsonObject partes,
            String nombreParte,
            String campo
    ) {

        JsonElement elemento =
                partes.get(nombreParte);

        if (elemento == null
                || !elemento.isJsonObject()) {

            return "";
        }

        return texto(
                elemento.getAsJsonObject(),
                campo
        );
    }

    private String texto(
            JsonObject padre,
            String campo
    ) {

        JsonElement elemento =
                padre.get(campo);

        return elemento == null
                || !elemento.isJsonPrimitive()
                ? ""
                : elemento.getAsString().trim();
    }

    private String fecha(Timestamp fecha) {

        return fecha == null
                ? ""
                : fecha.toString();
    }

    private String valor(String texto) {

        return texto == null
                ? ""
                : texto.trim();
    }

    private Integer numeroInteger(
            ResultSet rs,
            String columna
    ) throws SQLException {

        int numero = rs.getInt(columna);

        return rs.wasNull()
                ? null
                : numero;
    }

    private Long numeroLong(
            ResultSet rs,
            String columna
    ) throws SQLException {

        long numero = rs.getLong(columna);

        return rs.wasNull()
                ? null
                : numero;
    }

    private void exigirActualizacion(
            PreparedStatement ps,
            String mensaje
    ) throws SQLException {

        if (ps.executeUpdate() != 1) {

            throw new SQLException(mensaje);
        }
    }

    // =====================================================
    // EXCEPCION DE DUPLICIDAD
    // =====================================================

    public static final class CoincidenciasException
            extends Exception {

        private final List<Map<String, Object>>
                coincidencias;

        public CoincidenciasException(
                List<Map<String, Object>> coincidencias
        ) {

            super(
                    "Se detectaron posibles duplicidades antes de guardar."
            );

            this.coincidencias = coincidencias;
        }

        public List<Map<String, Object>>
        getCoincidencias() {

            return coincidencias;
        }
    }


    public Map<String, Object> registrarImprocedente(
            int idMateria,
            int idJuzgado,
            int idUsuario,
            String direccion,
            String descripcion,
            String partesJson,
            String motivo
    ) throws SQLException {

        if (valor(motivo).length() < 10
                || valor(motivo).length() > 4000) {

            throw new IllegalArgumentException(
                    "El motivo debe contener entre 10 y 4000 caracteres."
            );
        }

        JsonObject partes = parsearPartes(partesJson);

        validarMateriaPartes(partes, idMateria);

        ValidacionDatosOficialia.validarCaptura(
                partes, direccion, descripcion
        );

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                validarUsuarioJuzgado(
                        conn, idUsuario, idJuzgado
                );

                bloquearMateria(conn, idMateria);

                String tipoTramite = texto(partes, "tipoTramite");

                if (tipoTramite.isBlank()) {
                    tipoTramite = "DEMANDA";
                }

                long idRegistro = insertarRegistro(
                        conn,
                        idUsuario,
                        idJuzgado,
                        idMateria,
                        tipoTramite,
                        direccion,
                        descripcion,
                        GSON.toJson(partes)
                );

                int anio = LocalDate.now(
                        ZoneId.of("America/Mexico_City")
                ).getYear();

                String folio = String.format(
                        Locale.ROOT,
                        "FOL-J%02d-%d-%06d",
                        idJuzgado,
                        anio,
                        idRegistro
                );

                actualizarFolio(
                        conn, idRegistro, idJuzgado, folio
                );

                String sql = """
                        UPDATE OFICIALIA_REGISTROS
                        SET ESTATUS = 'IMPROCEDENTE',
                            MOTIVO_IMPROCEDENCIA = ?
                        WHERE ID_REGISTRO = ?
                          AND ID_JUZGADO = ?
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(sql)) {

                    ps.setString(1, motivo.trim());
                    ps.setLong(2, idRegistro);
                    ps.setInt(3, idJuzgado);

                    exigirActualizacion(
                            ps,
                            "No se pudo guardar la improcedencia."
                    );
                }

                registrarAuditoria(
                        conn,
                        idRegistro,
                        idUsuario,
                        "OFICIALIA_REGISTRO",
                        "estatus",
                        "REGISTRADO",
                        "IMPROCEDENTE"
                );

                conn.commit();

                Map<String, Object> resultado =
                        new HashMap<>();

                resultado.put("ok", true);
                resultado.put("idRegistro", idRegistro);
                resultado.put("folio", folio);
                resultado.put("folioRecepcion", folio);
                resultado.put("estatus", "IMPROCEDENTE");
                resultado.put("mensaje",
                        "Solicitud improcedente registrada correctamente.");

                return resultado;

            } catch (SQLException | RuntimeException e) {

                conn.rollback();
                throw e;
            }
        }
    }

}
