package mx.edu.utez.sij.model.oficialia;

public record ParteOficio(
        String nombreCompleto,
        String curpRfc,
        String tipoPersona,
        String telefono,
        String correoElectronico,
        String domicilio,
        String rolParte,
        boolean anonimo) {

}
