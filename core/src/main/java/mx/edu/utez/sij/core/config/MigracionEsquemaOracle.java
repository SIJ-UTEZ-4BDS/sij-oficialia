package mx.edu.utez.sij.core.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class MigracionEsquemaOracle {

    public static void main(String[] args) throws SQLException {

        System.out.println("====================================");
        System.out.println(" MIGRACION ORACLE - OFICIALIA");
        System.out.println("====================================");

        try (Connection conn = ConexionOracle.getConnection()) {

            System.out.println("CONEXION EXITOSA");

            // USUARIOS

            agregar(conn, "USUARIOS",
                    "NOMBRE_COMPLETO", "VARCHAR2(150 CHAR)");

            agregar(conn, "USUARIOS",
                    "CLAVE_EMPLEADO", "VARCHAR2(50 CHAR)");

            agregar(conn, "USUARIOS",
                    "ID_JUZGADO", "NUMBER");

            agregar(conn, "USUARIOS",
                    "TELEFONO_CONTACTO", "VARCHAR2(20 CHAR)");

            agregar(conn, "USUARIOS",
                    "CARGO_ESPECIFICO", "VARCHAR2(100 CHAR)");

            agregar(conn, "USUARIOS",
                    "MODULO_ADSCRIPCION", "VARCHAR2(50 CHAR)");

            agregar(conn, "USUARIOS",
                    "INTENTOS_FALLIDOS", "NUMBER DEFAULT 0");

            agregar(conn, "USUARIOS",
                    "BLOQUEADO_HASTA", "TIMESTAMP");

            // JUZGADOS

            agregar(conn, "JUZGADOS",
                    "NUMERO_JUZGADO", "VARCHAR2(40 CHAR)");

            agregar(conn, "JUZGADOS",
                    "ACTIVO", "NUMBER DEFAULT 1");

            // DISTRITOS

            agregar(conn, "DISTRITOS",
                    "CODIGO", "VARCHAR2(20 CHAR)");

            agregar(conn, "DISTRITOS",
                    "CABECERA", "VARCHAR2(120 CHAR)");

            agregar(conn, "DISTRITOS",
                    "ACTIVO", "NUMBER DEFAULT 1");

            // MATERIAS

            agregar(conn, "MATERIAS",
                    "CODIGO", "VARCHAR2(20 CHAR)");

            agregar(conn, "MATERIAS",
                    "DESCRIPCION", "VARCHAR2(500 CHAR)");

            agregar(conn, "MATERIAS",
                    "ACTIVO", "NUMBER DEFAULT 1");

            // MESAS

            agregar(conn, "MESAS",
                    "ID_JUZGADO", "NUMBER");

            agregar(conn, "MESAS",
                    "CLAVE_MESA", "VARCHAR2(30 CHAR)");

            agregar(conn, "MESAS",
                    "NOMBRE_MESA", "VARCHAR2(100 CHAR)");

            // OFICIALIA_REGISTROS

            agregar(conn, "OFICIALIA_REGISTROS",
                    "FOLIO", "VARCHAR2(40 CHAR)");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "ID_USUARIO", "NUMBER");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "ID_JUZGADO", "NUMBER");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "ID_MATERIA", "NUMBER");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "TIPO_TRAMITE", "VARCHAR2(30 CHAR)");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "DIRECCION_COMPLETA", "CLOB");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "DESCRIPCION_HECHOS", "CLOB");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "PARTES_JSON", "CLOB");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "ESTATUS", "VARCHAR2(40 CHAR)");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "MOTIVO_IMPROCEDENCIA", "CLOB");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "ACTIVO", "NUMBER DEFAULT 1");

            agregar(conn, "OFICIALIA_REGISTROS",
                    "FECHA_REGISTRO",
                    "TIMESTAMP DEFAULT CURRENT_TIMESTAMP");

            // OFICIALIA_EXPEDIENTES

            agregar(conn, "OFICIALIA_EXPEDIENTES",
                    "ID_MESA", "NUMBER");

            agregar(conn, "OFICIALIA_EXPEDIENTES",
                    "ESTATUS", "VARCHAR2(40 CHAR)");

            agregar(conn, "OFICIALIA_EXPEDIENTES",
                    "ACTIVO", "NUMBER DEFAULT 1");

            agregar(conn, "OFICIALIA_EXPEDIENTES",
                    "FECHA_RADICACION", "TIMESTAMP");

            System.out.println();
            System.out.println("====================================");
            System.out.println(" MIGRACION DE COLUMNAS FINALIZADA");
            System.out.println("====================================");

        }
    }

    private static void agregar(
            Connection conn,
            String tabla,
            String columna,
            String definicion) throws SQLException {

        if (existeColumna(conn, tabla, columna)) {

            System.out.println(
                    "[EXISTENTE] " + tabla + "." + columna
            );

            return;
        }

        String sql = "ALTER TABLE " + tabla
                + " ADD (" + columna
                + " " + definicion + ")";

        try (Statement stmt = conn.createStatement()) {

            stmt.executeUpdate(sql);

            System.out.println(
                    "[AGREGADA] " + tabla + "." + columna
            );

        }
    }

    private static boolean existeColumna(
            Connection conn,
            String tabla,
            String columna) throws SQLException {

        String sql = """
                SELECT COUNT(*)
                FROM USER_TAB_COLUMNS
                WHERE TABLE_NAME = ?
                  AND COLUMN_NAME = ?
                """;

        try (PreparedStatement ps =
                     conn.prepareStatement(sql)) {

            ps.setString(1, tabla);
            ps.setString(2, columna);

            try (ResultSet rs = ps.executeQuery()) {

                return rs.next() && rs.getInt(1) > 0;

            }
        }
    }
}