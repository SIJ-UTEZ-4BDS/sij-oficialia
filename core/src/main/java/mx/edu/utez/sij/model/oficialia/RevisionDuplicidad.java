package mx.edu.utez.sij.model.oficialia;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Confirmación temporal del servidor; nunca se reconstruye a partir de un booleano del cliente. */
public record RevisionDuplicidad(int idUsuario, int idJuzgado, int idMateria,
        String nombrePromovente, String curpRfcPromovente, String nombreDemandado,
        String curpRfcDemandado, String descripcion, Set<String> coincidencias, long expiraEn) {
    public static final String REVISADA = "oficialia_coincidencias_revisadas_servidor";
    public static final String AUTORIZADA = "oficialia_coincidencias_autorizadas_servidor";

    public static RevisionDuplicidad capturar(int idUsuario, int idJuzgado, int idMateria,
            String nombrePromovente, String curpRfcPromovente, String nombreDemandado,
            String curpRfcDemandado, String descripcion, List<Map<String,Object>> coincidencias) {
        return new RevisionDuplicidad(idUsuario, idJuzgado, idMateria, limpiar(nombrePromovente),
                limpiar(curpRfcPromovente), limpiar(nombreDemandado), limpiar(curpRfcDemandado),
                limpiar(descripcion), huellas(coincidencias), System.currentTimeMillis() + 30 * 60_000L);
    }

    public boolean autoriza(int usuario, int juzgado, int materia, String promovente, String idPromovente,
            String demandado, String idDemandado, String hechos, List<Map<String,Object>> actuales) {
        return System.currentTimeMillis() <= expiraEn && idUsuario == usuario && idJuzgado == juzgado
                && idMateria == materia && nombrePromovente.equals(limpiar(promovente))
                && curpRfcPromovente.equals(limpiar(idPromovente)) && nombreDemandado.equals(limpiar(demandado))
                && curpRfcDemandado.equals(limpiar(idDemandado)) && descripcion.equals(limpiar(hechos))
                && !coincidencias.isEmpty() && coincidencias.equals(huellas(actuales));
    }

    private static String limpiar(String s) { return s == null ? "" : s.trim(); }

    private static Set<String> huellas(List<Map<String,Object>> datos) {
        return datos.stream().map(d -> List.of(String.valueOf(d.get("fuente")),
                String.valueOf(d.get("idCoincidencia")), String.valueOf(d.get("folio")),
                String.valueOf(d.get("fecha")), String.valueOf(d.get("similitudes"))).toString())
                .collect(Collectors.toUnmodifiableSet());
    }
}
