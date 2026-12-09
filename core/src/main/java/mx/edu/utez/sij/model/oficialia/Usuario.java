package mx.edu.utez.sij.model.oficialia;

public record Usuario(
        int idUsuario,
        String claveEmpleado,
        String nombreCompleto,
        String correo,
        String telefono,
        String curp,
        String cargo,
        String modulo,
        String rol,
        Integer idJuzgado,
        String juzgado,
        boolean activo,
        int intentosFallidos,
        boolean bloqueado,
        String bloqueadoHasta,
        String fechaAlta) {

}
