package mx.edu.utez.sij.core.config;

import org.mindrot.jbcrypt.BCrypt;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class CrearUsuarioPruebaOficialia {

    public static void main(String[] args) throws Exception {

        String correo = "oficialia.prueba@example.com";
        String clave = "OFI-PRUEBA-01";
        String password = System.getenv("OFICIALIA_TEST_PASSWORD");

        if (password == null || password.length() < 8
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {

            throw new IllegalArgumentException(
                    "Configura una contraseña de prueba válida."
            );
        }

        try (Connection conn = ConexionOracle.getConnection()) {

            conn.setAutoCommit(false);

            try {

                String consulta = """
                        SELECT ID_USUARIO
                        FROM USUARIOS
                        WHERE LOWER(CORREO) = ?
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(consulta)) {

                    ps.setString(1, correo);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (rs.next()) {

                            System.out.println(
                                    "El usuario ya existe. No se modificara."
                            );

                            conn.rollback();
                            return;
                        }
                    }
                }

                int idRol;

                String sqlRol = """
                        SELECT ID_ROL
                        FROM ROLES
                        WHERE NOMBRE = 'ADMIN_OFICIALIA'
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(sqlRol);
                     ResultSet rs = ps.executeQuery()) {

                    if (!rs.next()) {

                        throw new Exception(
                                "No existe el rol ADMIN_OFICIALIA."
                        );
                    }

                    idRol = rs.getInt(1);
                }

                String hash = BCrypt.hashpw(
                        password,
                        BCrypt.gensalt(12)
                );

                String sql = """
                        INSERT INTO USUARIOS (
                            ID_ROL,
                            CORREO,
                            CONTRASENA_HASH,
                            ACTIVO,
                            NOMBRE_COMPLETO,
                            CLAVE_EMPLEADO,
                            ID_JUZGADO,
                            CARGO_ESPECIFICO,
                            MODULO_ADSCRIPCION,
                            INTENTOS_FALLIDOS,
                            FECHA_CREACION
                        )
                        VALUES (
                            ?, ?, ?, 1, ?, ?, ?, ?, ?, 0,
                            CURRENT_TIMESTAMP
                        )
                        """;

                try (PreparedStatement ps =
                             conn.prepareStatement(sql)) {

                    ps.setInt(1, idRol);
                    ps.setString(2, correo);
                    ps.setString(3, hash);
                    ps.setString(4, "Administrador de Prueba Oficialia");
                    ps.setString(5, clave);
                    ps.setInt(6, 21);
                    ps.setString(7, "Administrador de Oficialia");
                    ps.setString(8, "OFICIALIA");

                    ps.executeUpdate();
                }

                conn.commit();

                System.out.println(
                        "\n===== USUARIO REGISTRADO ====="
                );

                System.out.println("Correo: " + correo);
                System.out.println("Clave: " + clave);
                System.out.println("Rol: ADMIN_OFICIALIA");
                System.out.println("Juzgado ID: 21");

                System.out.println(
                        "USUARIO CREADO CORRECTAMENTE"
                );

            } catch (Exception e) {

                conn.rollback();
                throw e;
            }
        }
    }
}