package mx.edu.utez.sij.model.oficialia;

public record Juzgado(
        int idJuzgado,
        String numeroJuzgado,
        String nombreJuzgado,
        Integer idDistrito,
        String distrito,
        boolean activo) {

}
