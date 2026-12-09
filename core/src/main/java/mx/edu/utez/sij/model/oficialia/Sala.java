package mx.edu.utez.sij.model.oficialia;

public record Sala(
        int idSala,
        String nombreSala,
        int idDistrito,
        int idMateria,
        int idMagistrado,
        String magistrado) {

}
