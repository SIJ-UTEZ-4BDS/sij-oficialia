package mx.edu.utez.sij.core.config;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

@WebListener
public class DatabaseInitializer implements ServletContextListener {

    @Override
    public void contextInitialized(ServletContextEvent sce) {

        System.out.println("========================================");
        System.out.println(" SIJ MORELOS - INICIALIZACION ORACLE");
        System.out.println("========================================");

        try (Connection conn = ConexionOracle.getConnection()) {

            String sql = "SELECT 1 FROM DUAL";

            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {

                    System.out.println("[SIJ-Core] Conexion Oracle exitosa.");
                    System.out.println("[SIJ-Core] Base de datos disponible.");
                    System.out.println("[SIJ-Core] No se modificara el esquema.");

                } else {

                    throw new SQLException(
                            "Oracle no respondio correctamente."
                    );
                }
            }

            sce.getServletContext().setAttribute(
                    "oracleDisponible", true
            );

        } catch (SQLException e) {

            sce.getServletContext().setAttribute(
                    "oracleDisponible", false
            );

            sce.getServletContext().log(
                    "[SIJ-Core] Error al conectar con Oracle.", e
            );

            throw new IllegalStateException(
                    "No fue posible inicializar la conexion con Oracle.", e
            );
        }

        System.out.println("========================================");
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {

        System.out.println("[SIJ-Core] Aplicacion finalizada.");
    }
}