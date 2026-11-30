package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class ConexionOracle {

    private static final String URL =
            "jdbc:oracle:thin:@integradoranat_tp"
                    + "?TNS_ADMIN=C:/Oracle/Wallet_integradoranat";

    private ConexionOracle() {
    }

    public static Connection getConnection()
            throws SQLException {

        String usuario = System.getenv("ORACLE_USER");

        String contrasena = System.getenv("ORACLE_PASSWORD");

        if (usuario == null || usuario.isBlank()
                || contrasena == null || contrasena.isBlank()) {

            throw new SQLException(
                    "No se configuraron las credenciales de Oracle."
            );
        }

        try {

            Class.forName("oracle.jdbc.OracleDriver");

            return DriverManager.getConnection(
                    URL,
                    usuario,
                    contrasena
            );

        } catch (ClassNotFoundException e) {

            throw new SQLException(
                    "No se encontro el controlador JDBC de Oracle.",
                    e
            );
        }
    }
}