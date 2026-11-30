package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.nio.file.Files;
import java.nio.file.Path;

public class ConexionOracle {

    private ConexionOracle() {
    }

    public static Connection getConnection() throws SQLException {

        String wallet = System.getenv("ORACLE_WALLET");
        String usuario = System.getenv("ORACLE_USER");
        String contrasena = System.getenv("ORACLE_PASSWORD");

        if (wallet == null || wallet.isBlank()) {
            throw new SQLException(
                    "No se configuro la ruta de la Wallet."
            );
        }

        if (!Files.isRegularFile(Path.of(wallet, "tnsnames.ora"))
                || !Files.isRegularFile(Path.of(wallet, "cwallet.sso"))) {

            throw new SQLException(
                    "No se encontraron los archivos de la Wallet."
            );
        }

        if (usuario == null || usuario.isBlank()
                || contrasena == null || contrasena.isBlank()) {

            throw new SQLException(
                    "No se configuraron las credenciales de Oracle."
            );
        }

        String url = "jdbc:oracle:thin:@integradoranat_tp"
                + "?TNS_ADMIN=" + wallet.replace("\\", "/");

        try {

            Class.forName("oracle.jdbc.OracleDriver");

            return DriverManager.getConnection(
                    url,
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