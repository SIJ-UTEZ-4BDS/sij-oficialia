package mx.edu.utez.sij.model.oficialia;

public record Demanda(
        long idRegistro,
        String folio,
        Long idExpediente,
        String numeroExpediente,
        int idMateria,
        String materia,
        int idJuzgado,
        String juzgado,
        Integer idMesa,
        String mesa,
        int idCapturista,
        String capturista,
        String tipoTramite,
        String fechaRecepcion,
        String fechaRadicacion,
        String fechaFinalizacion,
        String estatus,
        boolean activo,
        boolean denunciaAnonima,
        String motivoImprocedencia) {

}
