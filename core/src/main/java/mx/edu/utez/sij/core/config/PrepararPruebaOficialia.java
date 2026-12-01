package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class PrepararPruebaOficialia {

    public static void main(String[] args) throws Exception {

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                int idMateria = 88;

                validarMateria(conn, idMateria);

                int idDistrito = crearDistrito(conn);

                int idJuzgado = crearJuzgado(
                        conn, idDistrito
                );

                int idMesa = crearMesa(
                        conn, idJuzgado, idMateria
                );

                conn.commit();

                System.out.println("\n===== PRUEBA OFICIALIA =====");

                System.out.println("Distrito ID: " + idDistrito);
                System.out.println("Juzgado ID: " + idJuzgado);
                System.out.println("Materia ID: " + idMateria);
                System.out.println("Mesa ID: " + idMesa);

                System.out.println(
                        "\nDATOS REGISTRADOS CORRECTAMENTE"
                );

            } catch (Exception e) {

                conn.rollback();

                throw e;
            }
        }
    }

    private static void validarMateria(
            Connection conn,
            int idMateria
    ) throws SQLException {

        String sql = """
                SELECT ID_MATERIA
                FROM MATERIAS
                WHERE ID_MATERIA = ?
                  AND UPPER(NOMBRE) = 'CIVIL'
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idMateria);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    throw new SQLException(
                            "La materia Civil no esta disponible."
                    );
                }
            }
        }
    }

    private static int crearDistrito(
            Connection conn
    ) throws SQLException {

        String consulta = """
                SELECT ID_DISTRITO
                FROM DISTRITOS
                WHERE NOMBRE = 'Distrito de prueba Oficialia'
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps = conn.prepareStatement(consulta);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {

                return rs.getInt(1);
            }
        }

        String sql = """
                INSERT INTO DISTRITOS (
                    NOMBRE,
                    CODIGO,
                    CABECERA,
                    ACTIVO
                )
                VALUES (?, ?, ?, 1)
                """;

        try (PreparedStatement ps = conn.prepareStatement(
                sql, new String[]{"ID_DISTRITO"})) {

            ps.setString(1, "Distrito de prueba Oficialia");
            ps.setString(2, "PRUEBA-OFI");
            ps.setString(3, "Cuernavaca");

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {

                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("No se obtuvo el ID del distrito.");
    }

    private static int crearJuzgado(
            Connection conn,
            int idDistrito
    ) throws SQLException {

        String consulta = """
                SELECT ID_JUZGADO
                FROM JUZGADOS
                WHERE NUMERO_JUZGADO = 'PRUEBA-OFI-01'
                  AND ID_DISTRITO = ?
                  AND ACTIVO = 1
                """;

        try (PreparedStatement ps = conn.prepareStatement(consulta)) {

            ps.setInt(1, idDistrito);

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {

                    return rs.getInt(1);
                }
            }
        }

        String sql = """
                INSERT INTO JUZGADOS (
                    ID_DISTRITO,
                    NUMERO_JUZGADO,
                    NOMBRE,
                    ACTIVO
                )
                VALUES (?, ?, ?, 1)
                """;

        try (PreparedStatement ps = conn.prepareStatement(
                sql, new String[]{"ID_JUZGADO"})) {

            ps.setInt(1, idDistrito);
            ps.setString(2, "PRUEBA-OFI-01");
            ps.setString(3, "Juzgado Civil de prueba Oficialia");

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {

                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("No se obtuvo el ID del juzgado.");
    }

    private static int crearMesa(
            Connection conn,
            int idJuzgado,
            int idMateria
    ) throws SQLException {

        String consulta = """
                SELECT ID_MESA
                FROM MESAS
                WHERE ID_JUZGADO = ?
                  AND ID_MATERIA = ?
                  AND NOMBRE_MESA = 'Mesa Civil 01 - Prueba Oficialia'
                  AND UPPER(ESTADO) = 'ACTIVA'
                """;

        try (PreparedStatement ps = conn.prepareStatement(consulta)) {

            ps.setInt(1, idJuzgado);
            ps.setInt(2, idMateria);

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {

                    return rs.getInt(1);
                }
            }
        }

        String sql = """
                INSERT INTO MESAS (
                    ID_JUZGADO,
                    ID_MATERIA,
                    NOMBRE_MESA,
                    ESTADO
                )
                VALUES (?, ?, ?, ?)
                """;

        try (PreparedStatement ps = conn.prepareStatement(
                sql, new String[]{"ID_MESA"})) {

            ps.setInt(1, idJuzgado);
            ps.setInt(2, idMateria);
            ps.setString(3, "Mesa Civil 01 - Prueba Oficialia");
            ps.setString(4, "Activa");

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {

                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("No se obtuvo el ID de la mesa.");
    }
}