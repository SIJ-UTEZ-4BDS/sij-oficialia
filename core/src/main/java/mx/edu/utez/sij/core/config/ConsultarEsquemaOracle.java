package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class ConsultarEsquemaOracle {

    public static void main(String[] args) {

        String[] tablas = {
                "USUARIOS",
                "ROLES",
                "ADMINISTRADORES",
                "JUZGADOS",
                "DISTRITOS",
                "MUNICIPIOS",
                "MATERIAS",
                "MESAS",
                "OFICIALIA_EXPEDIENTES",
                "OFICIALIA_REGISTROS",
                "AUDITORIA",
                "SALAS",
                "MAGISTRADOS",
                "TOCAS",
                "AUDIENCIAS"
        };

        String sql = """
                SELECT COLUMN_NAME,
                       DATA_TYPE,
                       DATA_LENGTH,
                       NULLABLE,
                       DATA_DEFAULT
                FROM USER_TAB_COLUMNS
                WHERE TABLE_NAME = ?
                ORDER BY COLUMN_ID
                """;

        String sqlRelaciones = """
                SELECT c.CONSTRAINT_TYPE,
                       cc.COLUMN_NAME,
                       r.TABLE_NAME AS TABLA_REFERENCIA,
                       rc.COLUMN_NAME AS COLUMNA_REFERENCIA
                FROM USER_CONSTRAINTS c
                JOIN USER_CONS_COLUMNS cc
                    ON c.CONSTRAINT_NAME = cc.CONSTRAINT_NAME
                LEFT JOIN USER_CONSTRAINTS r
                    ON c.R_CONSTRAINT_NAME = r.CONSTRAINT_NAME
                    AND c.R_OWNER = r.OWNER
                LEFT JOIN USER_CONS_COLUMNS rc
                    ON r.CONSTRAINT_NAME = rc.CONSTRAINT_NAME
                    AND cc.POSITION = rc.POSITION
                WHERE c.TABLE_NAME = ?
                  AND c.CONSTRAINT_TYPE IN ('P', 'R', 'U')
                ORDER BY c.CONSTRAINT_TYPE,
                         c.CONSTRAINT_NAME,
                         cc.POSITION
                """;

        try (Connection conexion = ConexionOracle.getConnection()) {

            System.out.println("CONEXION ORACLE EXITOSA");

            for (String tabla : tablas) {

                System.out.println("\n========================================");
                System.out.println("TABLA: " + tabla);
                System.out.println("========================================");

                try (PreparedStatement ps =
                             conexion.prepareStatement(sql)) {

                    ps.setString(1, tabla);

                    try (ResultSet rs = ps.executeQuery()) {

                        while (rs.next()) {

                            System.out.println(
                                    rs.getString("COLUMN_NAME")
                                            + " | "
                                            + rs.getString("DATA_TYPE")
                                            + " | Longitud: "
                                            + rs.getInt("DATA_LENGTH")
                                            + " | Nulo: "
                                            + rs.getString("NULLABLE")
                                            + " | Default: "
                                            + rs.getString("DATA_DEFAULT")
                            );
                        }
                    }
                }

                System.out.println("\nCLAVES Y RELACIONES:");

                try (PreparedStatement ps =
                             conexion.prepareStatement(sqlRelaciones)) {

                    ps.setString(1, tabla);

                    try (ResultSet rs = ps.executeQuery()) {

                        while (rs.next()) {

                            String tipo = rs.getString("CONSTRAINT_TYPE");

                            String descripcion = switch (tipo) {
                                case "P" -> "PRIMARY KEY";
                                case "R" -> "FOREIGN KEY";
                                case "U" -> "UNIQUE";
                                default -> tipo;
                            };

                            System.out.println(
                                    descripcion
                                            + " | "
                                            + rs.getString("COLUMN_NAME")
                                            + " | Referencia: "
                                            + rs.getString("TABLA_REFERENCIA")
                                            + "."
                                            + rs.getString("COLUMNA_REFERENCIA")
                            );
                        }
                    }
                }
            }

            System.out.println("\nCONSULTA FINALIZADA CORRECTAMENTE");

        } catch (Exception e) {

            System.err.println("ERROR AL CONSULTAR EL ESQUEMA");

            throw new IllegalStateException(e);
        }
    }
}