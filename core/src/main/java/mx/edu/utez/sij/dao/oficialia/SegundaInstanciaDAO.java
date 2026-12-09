package mx.edu.utez.sij.dao.oficialia;

import mx.edu.utez.sij.core.config.ConexionOracle;
import mx.edu.utez.sij.model.oficialia.Sala;
import java.sql.*;
import java.util.*;

public class SegundaInstanciaDAO {
    public Map<String, Object> consultarSituacion(int idExpediente, int idJuzgado) throws SQLException {
        String sql = """
            SELECT e.NUMERO_EXPEDIENTE, r.ID_MATERIA, j.ID_DISTRITO,
                   d.NOMBRE AS DISTRITO, e.ESTATUS,
                   t.FOLIO_TOCA, t.ESTADO AS ESTADO_TOCA,
                   CASE WHEN EXISTS (SELECT 1 FROM AUDIENCIAS a
                       WHERE a.ID_EXPEDIENTE=e.ID_EXPEDIENTE
                       AND UPPER(TRIM(a.ESTADO))='FINALIZADA') THEN 1 ELSE 0 END AS AUDIENCIA_FINALIZADA
            FROM OFICIALIA_EXPEDIENTES e
            JOIN OFICIALIA_REGISTROS r ON r.ID_REGISTRO=e.ID_REGISTRO
            JOIN JUZGADOS j ON j.ID_JUZGADO=r.ID_JUZGADO
            LEFT JOIN DISTRITOS d ON d.ID_DISTRITO=j.ID_DISTRITO
            LEFT JOIN TOCAS t ON t.ID_EXPEDIENTE=e.ID_EXPEDIENTE
            WHERE e.ID_EXPEDIENTE=? AND r.ID_JUZGADO=?
              AND r.ACTIVO=1 AND NVL(e.ACTIVO,1)=1
            """;
        try (Connection conn = ConexionOracle.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1,idExpediente); ps.setInt(2,idJuzgado);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                Map<String,Object> resultado = new LinkedHashMap<>();
                resultado.put("numeroExpediente",rs.getString("NUMERO_EXPEDIENTE"));
                resultado.put("distrito",rs.getString("DISTRITO"));
                resultado.put("estatus",rs.getString("ESTATUS"));
                resultado.put("folioToca",rs.getString("FOLIO_TOCA"));
                resultado.put("estadoToca",rs.getString("ESTADO_TOCA"));
                resultado.put("audienciaFinalizada",rs.getInt("AUDIENCIA_FINALIZADA")==1);
                int idMateria=rs.getInt("ID_MATERIA");
                int idDistrito=rs.getInt("ID_DISTRITO");
                resultado.put("salas",consultarSalas(conn,idMateria,idDistrito));
                return resultado;
            }
        }
    }

    private List<Map<String,Object>> consultarSalas(Connection conn, int idMateria, int idDistrito) throws SQLException {
        List<Map<String,Object>> salas = new ArrayList<>();
        if (idMateria<=0 || idDistrito<=0) return salas;
        String sql = """
            SELECT s.ID_SALA, s.NOMBRE_SALA, m.ID_MAGISTRADO, u.NOMBRE_COMPLETO
            FROM SALAS s
            JOIN MAGISTRADOS m ON m.ID_MAGISTRADO=s.ID_MAGISTRADO
            JOIN USUARIOS u ON u.ID_USUARIO=m.ID_USUARIO
            WHERE s.ID_MATERIA=? AND s.ID_DISTRITO=?
              AND UPPER(TRIM(s.ESTADO))='ASIGNADA' AND u.ACTIVO=1
            ORDER BY s.NOMBRE_SALA,s.ID_SALA
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1,idMateria); ps.setInt(2,idDistrito);
            try (ResultSet rs = ps.executeQuery()) {
                while(rs.next()) {
                    Map<String,Object> sala = new LinkedHashMap<>();
                    Sala dato = new Sala(rs.getInt("ID_SALA"), rs.getString("NOMBRE_SALA"),
                            idDistrito, idMateria, rs.getInt("ID_MAGISTRADO"), rs.getString("NOMBRE_COMPLETO"));
                    sala.put("idSala", dato.idSala());
                    sala.put("nombreSala", dato.nombreSala());
                    sala.put("idMagistrado", dato.idMagistrado());
                    sala.put("magistrado", dato.magistrado());
                    salas.add(sala);
                }
            }
        }
        return salas;
    }
}
