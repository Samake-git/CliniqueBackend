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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Rédaction assistée et impression des ordonnances (droits PRESCRIPTIONS.*). */
@RestController
@RequestMapping("/api/medecin/prescriptions")
@ModuleRequis(ModuleStructure.CONSULTATIONS)
public class OrdonnanceController {
    private final OrdonnanceService ordonnances;
    private final Gestion.Clinique.Samake.Dossier.SecretMedical secret;

    public OrdonnanceController(OrdonnanceService ordonnances, Gestion.Clinique.Samake.Dossier.SecretMedical secret) {
        this.secret = secret;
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
        if (controle.patientId() == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Choisissez le patient.");
        return ordonnances.alertes(controle.patientId(), controle.poids(), controle.medicaments());
    }

    @PostMapping("/complete")
    public Prescription creer(@RequestBody OrdonnanceService.Requete requete) {
        return ordonnances.creer(requete);
    }

    /** Cachet personnel du médecin connecté, imprimé sur ses ordonnances (celui de la clinique reste à part). */
    @GetMapping("/mon-cachet")
    public ResponseEntity<org.springframework.core.io.Resource> monCachet() {
        var image = ordonnances.cachet();
        if (image == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").contentType(MediaType.IMAGE_PNG).body(image);
    }

    @PostMapping("/mon-cachet")
    public ResponseEntity<Void> deposerCachet(@RequestParam("fichier") MultipartFile fichier) {
        ordonnances.enregistrerCachet(fichier);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/mon-cachet")
    public ResponseEntity<Void> retirerCachet() {
        ordonnances.retirerCachet();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable int id) {
        secret.prescription(id);
        var document = ordonnances.pdf(id, StructureContext.id());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(document.nom()).build().toString())
                .body(document.contenu());
    }
}
