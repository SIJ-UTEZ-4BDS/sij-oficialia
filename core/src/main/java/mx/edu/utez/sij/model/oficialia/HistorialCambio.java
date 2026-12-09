package mx.edu.utez.sij.model.oficialia;

public record HistorialCambio(
        long idAuditoria,
        String folio,
        String fuente,
        String accion,
        String campo,
        String valorAnterior,
        String valorNuevo,
        String fecha,
        String responsable) {

}
