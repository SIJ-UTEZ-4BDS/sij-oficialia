package mx.edu.utez.sij.model.oficialia;

public record AnexoOficialia(
        long idAnexo, long idRegistro, long idUsuario,
        String nombreArchivo, String tipoDocumento, String publicId,
        String urlArchivo, long tamanoBytes, String mimeType,
        String fechaCarga, boolean activo) {
}