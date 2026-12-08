package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Dossier patient structuré. Données cliniques : droits DOSSIER.*, module Consultations. */
@ModuleRequis(ModuleStructure.CONSULTATIONS)
@RestController
public class DossierPatientController {
    private final DossierPatientService dossiers;

    public DossierPatientController(DossierPatientService dossiers) {
        this.dossiers = dossiers;
    }

    @GetMapping("/api/dossiers/{patientId}")
    public Vues.Dossier consulter(@PathVariable Long patientId) {
        return dossiers.consulter(patientId);
    }

    @GetMapping("/api/cim10")
    public List<Vues.CodeCim10> rechercherCim10(@RequestParam(defaultValue = "") String q) {
        return dossiers.rechercherCim10(q);
    }

    @PostMapping("/api/dossiers/{patientId}/allergies")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.AllergieVue ajouterAllergie(@PathVariable Long patientId, @RequestBody Demandes.Allergie demande,
                                            @AuthenticationPrincipal Utilisateur auteur) {
        return dossiers.ajouterAllergie(patientId, demande, auteur);
    }

    @PostMapping("/api/dossiers/{patientId}/allergies/{id}/retirer")
    public Vues.AllergieVue retirerAllergie(@PathVariable Long patientId, @PathVariable Long id,
                                            @RequestBody Demandes.Motif motif) {
        return dossiers.retirerAllergie(patientId, id, motif);
    }

    @PostMapping("/api/dossiers/{patientId}/antecedents")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.AntecedentVue ajouterAntecedent(@PathVariable Long patientId, @RequestBody Demandes.Antecedent demande,
                                                @AuthenticationPrincipal Utilisateur auteur) {
        return dossiers.ajouterAntecedent(patientId, demande, auteur);
    }

    @PostMapping("/api/dossiers/{patientId}/antecedents/{id}/retirer")
    public Vues.AntecedentVue retirerAntecedent(@PathVariable Long patientId, @PathVariable Long id,
                                                @RequestBody Demandes.Motif motif) {
        return dossiers.retirerAntecedent(patientId, id, motif);
    }

    @PostMapping("/api/dossiers/{patientId}/diagnostics")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.DiagnosticVue ajouterDiagnostic(@PathVariable Long patientId, @RequestBody Demandes.Diagnostic demande,
                                                @AuthenticationPrincipal Utilisateur auteur) {
        return dossiers.ajouterDiagnostic(patientId, demande, auteur);
    }

    @PostMapping("/api/dossiers/{patientId}/diagnostics/{id}/confirmer")
    public Vues.DiagnosticVue confirmerDiagnostic(@PathVariable Long patientId, @PathVariable Long id) {
        return dossiers.confirmerDiagnostic(patientId, id);
    }

    @PostMapping("/api/dossiers/{patientId}/diagnostics/{id}/annuler")
    public Vues.DiagnosticVue annulerDiagnostic(@PathVariable Long patientId, @PathVariable Long id,
                                                @RequestBody Demandes.Motif motif) {
        return dossiers.annulerDiagnostic(patientId, id, motif);
    }
}
