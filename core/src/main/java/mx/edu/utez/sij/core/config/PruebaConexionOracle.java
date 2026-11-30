package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class PruebaConexionOracle {

    public static void main(String[] args) {

        System.out.println("================================");
        System.out.println(" PRUEBA DE CONEXION ORACLE - SIJ");
        System.out.println("================================");

        try (Connection conexion = ConexionOracle.getConnection()) {

            System.out.println("CONEXION EXITOSA");

            System.out.println(
                    "Base de datos: "
                            + conexion.getMetaData().getDatabaseProductName()
            );

            System.out.println(
                    "Usuario: "
                            + conexion.getMetaData().getUserName()
            );

            String sql = "SELECT TABLE_NAME FROM USER_TABLES ORDER BY TABLE_NAME";

            try (PreparedStatement ps = conexion.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {

                System.out.println("\nTABLAS DISPONIBLES:");
                System.out.println("------------------------------");

                int total = 0;

                while (rs.next()) {

                    System.out.println(rs.getString("TABLE_NAME"));

                    total++;
                }

                System.out.println("------------------------------");
                System.out.println("Total de tablas: " + total);
            }

        } catch (Exception e) {

            System.out.println("ERROR DE CONEXION");

            System.out.println(e.getMessage());

            e.printStackTrace();
        }
    }
}