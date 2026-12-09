package mx.edu.utez.sij.controller.api.oficialia;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import mx.edu.utez.sij.core.util.JsonResponseUtil;
import mx.edu.utez.sij.dao.oficialia.AnexoOficialiaDAO;
import mx.edu.utez.sij.model.oficialia.AnexoOficialia;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.SQLException;
import java.util.*;

@WebServlet("/api/oficialia/anexos")
@MultipartConfig(maxFileSize = 10485760L, maxRequestSize = 11534336L)
public class AnexoOficialiaServlet extends HttpServlet {
    private final AnexoOficialiaDAO dao = new AnexoOficialiaDAO();
    private static final long MAX_ARCHIVO = 10L * 1024 * 1024;
    private static final Set<String> TIPOS = Set.of("DEMANDA", "IDENTIFICACION", "EVIDENCIA", "ANEXO", "OFICIO", "OTRO");

    private long numero(Object valor) {
        try { return Long.parseLong(String.valueOf(valor)); }
        catch (NumberFormatException e) { return -1; }
    }

    private void error(HttpServletResponse resp, int estado, String mensaje) throws IOException {
        JsonResponseUtil.sendMessage(resp, estado, false, mensaje);
    }

    private long[] sesion(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession s = req.getSession(false);
        if (s == null || numero(s.getAttribute("idUsuario")) <= 0) {
            error(resp, 401, "Sesion no activa."); return null;
        }
        String rol = String.valueOf(s.getAttribute("rol"));
        if (!Set.of("ADMIN_OFICIALIA", "OPERADOR_OFICIALIA").contains(rol)) {
            error(resp, 403, "Sin permiso para consultar anexos."); return null;
        }
        Object juzgado = s.getAttribute("id_juzgado");
        if (juzgado == null) juzgado = s.getAttribute("idJuzgado");
        long idJuzgado = numero(juzgado);
        if (idJuzgado <= 0) { error(resp, 403, "Sin juzgado asignado."); return null; }
        return new long[]{numero(s.getAttribute("idUsuario")), idJuzgado};
    }

    private Path carpeta() {
        String ruta = System.getenv("OFICIALIA_ANEXOS_DIR");
        return (ruta == null || ruta.isBlank()
            ? Path.of(System.getProperty("user.home"), "SIJ-Anexos-Privados")
            : Path.of(ruta)).toAbsolutePath().normalize();
    }

    private boolean esLocal(String publicId) {
        return publicId != null && publicId.matches("local-[0-9a-f-]{36}");
    }

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setHeader("Cache-Control", "no-store");
        long[] s = sesion(req, resp);
        if (s == null) return;
        long idRegistro = numero(req.getParameter("idRegistro"));
        long idAnexo = numero(req.getParameter("idAnexo"));
        try {
            if (idRegistro <= 0 || !dao.existeExpediente(idRegistro, s[1])) {
                error(resp, 404, "Expediente no disponible."); return;
            }
            List<AnexoOficialia> anexos = dao.consultarAnexos(idRegistro, s[1]);
            if (req.getParameter("idAnexo") != null) {
                AnexoOficialia anexo = anexos.stream().filter(a -> a.idAnexo() == idAnexo).findFirst().orElse(null);
                if (anexo == null || !esLocal(anexo.publicId())) {
                    error(resp, 404, "Archivo no disponible en este servidor."); return;
                }
                Path archivo = carpeta().resolve(anexo.publicId() + ".pdf");
                if (!Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS)) {
                    error(resp, 404, "Archivo no disponible en este servidor."); return;
                }
                resp.setContentType("application/pdf");
                resp.setHeader("X-Content-Type-Options", "nosniff");
                resp.setHeader("Content-Disposition", "attachment; filename=anexo-" + idAnexo + ".pdf");
                resp.setContentLengthLong(Files.size(archivo));
                Files.copy(archivo, resp.getOutputStream());
                return;
            }
            List<Map<String,Object>> resultado = new ArrayList<>();
            for (AnexoOficialia a : anexos) {
                Map<String,Object> fila = new HashMap<>();
                fila.put("idAnexo", a.idAnexo());
                fila.put("nombreArchivo", a.nombreArchivo());
                fila.put("tipoDocumento", a.tipoDocumento());
                fila.put("fechaCarga", a.fechaCarga());
                fila.put("tamanoBytes", a.tamanoBytes());
                fila.put("disponible", esLocal(a.publicId()) && Files.isRegularFile(carpeta().resolve(a.publicId() + ".pdf"), LinkOption.NOFOLLOW_LINKS));
                resultado.add(fila);
            }
            JsonResponseUtil.sendJson(resp, 200, Map.of("ok", true, "anexos", resultado));
        } catch (SQLException e) {
            log("Error consultando anexos", e);
            error(resp, 500, "No se pudieron consultar los anexos.");
        }
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setHeader("Cache-Control", "no-store");
        long[] s = sesion(req, resp);
        if (s == null) return;
        if (!"1".equals(req.getHeader("X-Oficialia"))) { error(resp, 403, "Peticion no autorizada."); return; }
        String origin = req.getHeader("Origin");
        if (origin != null) {
            String url = req.getRequestURL().toString();
            String esperado = url.substring(0, url.indexOf('/', url.indexOf("://") + 3));
            if (!origin.equals(esperado)) { error(resp, 403, "Origen no autorizado."); return; }
        }
        Part archivo = null;
        Path destino = null;
        boolean registrado = false;
        try {
            long idRegistro = numero(req.getParameter("idRegistro"));
            String tipoDocumento = req.getParameter("tipoDocumento");
            if (idRegistro <= 0 || tipoDocumento == null || !TIPOS.contains(tipoDocumento)) {
                error(resp, 400, "Expediente o tipo de documento invalido."); return;
            }
            if (!dao.existeExpediente(idRegistro, s[1])) { error(resp, 404, "Expediente no disponible."); return; }
            archivo = req.getPart("archivo");
            if (archivo == null || archivo.getSize() < 5 || archivo.getSize() > MAX_ARCHIVO) {
                error(resp, 400, "Selecciona un PDF de hasta 10 MB."); return;
            }
            String nombreArchivo = archivo.getSubmittedFileName();
            if (nombreArchivo == null) { error(resp, 400, "Nombre invalido."); return; }
            nombreArchivo = nombreArchivo.replace('\\', '/');
            nombreArchivo = nombreArchivo.substring(nombreArchivo.lastIndexOf('/') + 1);
            if (nombreArchivo.length() > 255 || !nombreArchivo.toLowerCase(Locale.ROOT).endsWith(".pdf")
                || nombreArchivo.codePoints().anyMatch(Character::isISOControl)) {
                error(resp, 400, "Nombre de PDF invalido."); return;
            }
            try (InputStream in = archivo.getInputStream()) {
                if (!"%PDF-".equals(new String(in.readNBytes(5), StandardCharsets.US_ASCII))) {
                    error(resp, 400, "El archivo no tiene firma PDF."); return;
                }
            }
            String publicId = "local-" + UUID.randomUUID();
            Files.createDirectories(carpeta());
            destino = carpeta().resolve(publicId + ".pdf");
            try (InputStream in = archivo.getInputStream()) { Files.copy(in, destino); }
            registrado = dao.guardarAnexo(idRegistro, s[0], s[1], nombreArchivo, tipoDocumento, publicId, archivo.getSize());
            if (!registrado) { error(resp, 404, "Expediente no disponible."); return; }
            JsonResponseUtil.sendJson(resp, 201, Map.of("ok", true, "mensaje", "Anexo guardado."));
        } catch (IllegalStateException | ServletException e) {
            error(resp, 400, "Archivo invalido o demasiado grande.");
        } catch (SQLException | IOException e) {
            log("Error guardando anexo", e);
            if (!resp.isCommitted()) error(resp, 500, "No se pudo guardar el anexo.");
        } finally {
            if (!registrado && destino != null) {
                try { Files.deleteIfExists(destino); } catch (IOException e) { log("No se pudo limpiar el archivo", e); }
            }
            if (archivo != null) { try { archivo.delete(); } catch (IOException e) { log("No se pudo limpiar el temporal", e); } }
        }
    }
}