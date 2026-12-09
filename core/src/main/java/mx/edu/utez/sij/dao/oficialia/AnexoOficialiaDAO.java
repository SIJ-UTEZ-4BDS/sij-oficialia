package mx.edu.utez.sij.dao.oficialia;

import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.model.oficialia.AnexoOficialia;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class AnexoOficialiaDAO {
    private static final String AMBITO = """
        FROM OFICIALIA_REGISTROS r
        JOIN OFICIALIA_EXPEDIENTES x ON x.ID_REGISTRO = r.ID_REGISTRO
        WHERE r.ID_REGISTRO = ? AND r.ID_JUZGADO = ?
          AND r.ACTIVO = 1 AND NVL(x.ACTIVO, 1) = 1
        """;

    public boolean existeExpediente(long idRegistro, long idJuzgado) throws SQLException {
        try (Connection c = ConexionOracle.getConnection();
             PreparedStatement p = c.prepareStatement("SELECT 1 " + AMBITO)) {
            p.setLong(1, idRegistro);
            p.setLong(2, idJuzgado);
            try (ResultSet r = p.executeQuery()) { return r.next(); }
        }
    }

    public List<AnexoOficialia> consultarAnexos(long idRegistro, long idJuzgado) throws SQLException {
        String sql = """
            SELECT a.ID_ANEXO, a.ID_REGISTRO, a.ID_USUARIO, a.NOMBRE_ARCHIVO,
                   a.TIPO_DOCUMENTO, a.PUBLIC_ID, a.URL_ARCHIVO, a.TAMANO_BYTES,
                   a.MIME_TYPE, a.FECHA_CARGA, a.ACTIVO
            FROM OFICIALIA_ANEXOS a
            JOIN OFICIALIA_REGISTROS r ON r.ID_REGISTRO = a.ID_REGISTRO
            JOIN OFICIALIA_EXPEDIENTES x ON x.ID_REGISTRO = r.ID_REGISTRO
            WHERE a.ID_REGISTRO = ? AND r.ID_JUZGADO = ? AND a.ACTIVO = 1
              AND r.ACTIVO = 1 AND NVL(x.ACTIVO, 1) = 1
            ORDER BY a.FECHA_CARGA DESC, a.ID_ANEXO DESC
            """;
        List<AnexoOficialia> anexos = new ArrayList<>();
        try (Connection c = ConexionOracle.getConnection();
             PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, idRegistro);
            p.setLong(2, idJuzgado);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    anexos.add(new AnexoOficialia(r.getLong("ID_ANEXO"),
                        r.getLong("ID_REGISTRO"), r.getLong("ID_USUARIO"),
                        r.getString("NOMBRE_ARCHIVO"), r.getString("TIPO_DOCUMENTO"),
                        r.getString("PUBLIC_ID"), r.getString("URL_ARCHIVO"),
                        r.getLong("TAMANO_BYTES"), r.getString("MIME_TYPE"),
                        r.getTimestamp("FECHA_CARGA").toLocalDateTime().toString(),
                        r.getInt("ACTIVO") == 1));
                }
            }
        }
        return anexos;
    }

    public boolean guardarAnexo(long idRegistro, long idUsuario, long idJuzgado,
            String nombreArchivo, String tipoDocumento, String publicId, long tamanoBytes)
            throws SQLException {
        String sql = """
            INSERT INTO OFICIALIA_ANEXOS
            (ID_REGISTRO, ID_USUARIO, NOMBRE_ARCHIVO, TIPO_DOCUMENTO,
             PUBLIC_ID, TAMANO_BYTES, MIME_TYPE, ACTIVO)
            SELECT r.ID_REGISTRO, ?, ?, ?, ?, ?, 'application/pdf', 1
            """ + AMBITO;
        try (Connection c = ConexionOracle.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement p = c.prepareStatement(sql)) {
                p.setLong(1, idUsuario);
                p.setString(2, nombreArchivo);
                p.setString(3, tipoDocumento);
                p.setString(4, publicId);
                p.setLong(5, tamanoBytes);
                p.setLong(6, idRegistro);
                p.setLong(7, idJuzgado);
                int filas = p.executeUpdate();
                c.commit();
                return filas == 1;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }
}