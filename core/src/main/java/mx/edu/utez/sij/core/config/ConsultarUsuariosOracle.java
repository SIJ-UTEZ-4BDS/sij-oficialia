package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class ConsultarUsuariosOracle {

    public static void main(String[] args) throws Exception {

        String insertar = """
                INSERT INTO ROLES (NOMBRE, DESCRIPCION)
                SELECT ?, ? FROM DUAL
                WHERE NOT EXISTS (
                    SELECT 1 FROM ROLES WHERE NOMBRE = ?
                )
                """;

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                try (PreparedStatement ps =
                             conn.prepareStatement(insertar)) {

                    ps.setString(1, "OPERADOR_OFICIALIA");
                    ps.setString(2, "Capturista de Oficialia de Partes");
                    ps.setString(3, "OPERADOR_OFICIALIA");
                    ps.executeUpdate();

                    ps.setString(1, "SECRETARIO_OFICIALIA");
                    ps.setString(2, "Oficial Turnador");
                    ps.setString(3, "SECRETARIO_OFICIALIA");
                    ps.executeUpdate();
                }

                conn.commit();

                System.out.println("ROLES AGREGADOS CORRECTAMENTE");

            } catch (Exception e) {

                conn.rollback();
                throw e;
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT ID_ROL, NOMBRE FROM ROLES ORDER BY ID_ROL");
                 ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    System.out.println(
                            rs.getInt("ID_ROL")
                                    + " | "
                                    + rs.getString("NOMBRE")
                    );
                }
            }
        }
    }
}