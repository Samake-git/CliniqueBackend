package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Prescription;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.Service.OrdonnanceService;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Rédaction assistée et impression des ordonnances (droits PRESCRIPTIONS.*). */
@RestController
@RequestMapping("/api/medecin/prescriptions")
@ModuleRequis(ModuleStructure.CONSULTATIONS)
public class OrdonnanceController {
    private final OrdonnanceService ordonnances;

    public OrdonnanceController(OrdonnanceService ordonnances) {
        this.ordonnances = ordonnances;
    }

    public record Controle(Long patientId, Double poids, List<String> medicaments) {}

    @GetMapping("/contexte/{patientId}")
    public OrdonnanceService.Contexte contexte(@PathVariable Long patientId) {
        return ordonnances.contexte(patientId);
    }

    @GetMapping("/medicaments")
    public List<OrdonnanceService.Medicament> medicaments() {
        return ordonnances.medicaments();
    }

    /** Contrôles avant enregistrement (POST pour transmettre la liste ; demande le droit de créer une ordonnance). */
    @PostMapping("/controle")
    public List<OrdonnanceService.Alerte> controle(@RequestBody Controle controle) {
        return ordonnances.alertes(controle.patientId(), controle.poids(), controle.medicaments());
    }

    @PostMapping("/complete")
    public Prescription creer(@RequestBody OrdonnanceService.Requete requete) {
        return ordonnances.creer(requete);
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable int id) {
        var document = ordonnances.pdf(id, StructureContext.id());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(document.nom()).build().toString())
                .body(document.contenu());
    }
}
