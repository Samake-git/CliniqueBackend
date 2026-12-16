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
    private final ProtectionDossier protection;

    public DossierPatientController(DossierPatientService dossiers, ProtectionDossier protection) {
        this.dossiers = dossiers;
        this.protection = protection;
    }

    public record DemandeOuverture(String motDePasse) {}
    public record DemandeMedecin(Long medecinId) {}
    public record DemandeTransfert(Long medecinId, String motDePasse) {}

    /** Ouvrir le dossier : retaper son mot de passe. Le premier médecin qui l'ouvre en devient propriétaire. */
    @PostMapping("/api/dossiers/{patientId}/ouvrir")
    public ProtectionDossier.Ouverture ouvrir(@PathVariable Long patientId, @RequestBody DemandeOuverture demande,
                                              @AuthenticationPrincipal Utilisateur moi) {
        return protection.ouvrir(patientId, demande.motDePasse(), moi);
    }

    @GetMapping("/api/dossiers/{patientId}/acces")
    public ProtectionDossier.Acces acces(@PathVariable Long patientId,
                                         @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                         @AuthenticationPrincipal Utilisateur moi) {
        return protection.consulter(patientId, jeton, moi);
    }

    @PostMapping("/api/dossiers/{patientId}/acces")
    public ProtectionDossier.Acces associer(@PathVariable Long patientId, @RequestBody DemandeMedecin demande,
                                            @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                            @AuthenticationPrincipal Utilisateur moi) {
        return protection.associer(patientId, demande.medecinId(), jeton, moi);
    }

    @DeleteMapping("/api/dossiers/{patientId}/acces/{medecinId}")
    public ProtectionDossier.Acces retirer(@PathVariable Long patientId, @PathVariable Long medecinId,
                                           @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                           @AuthenticationPrincipal Utilisateur moi) {
        return protection.retirer(patientId, medecinId, jeton, moi);
    }

    @PutMapping("/api/dossiers/{patientId}/proprietaire")
    public void confier(@PathVariable Long patientId, @RequestBody DemandeTransfert demande,
                        @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                        @AuthenticationPrincipal Utilisateur moi) {
        protection.confier(patientId, demande.medecinId(), jeton, demande.motDePasse(), moi);
    }

    @GetMapping("/api/dossiers/{patientId}")
    public Vues.Dossier consulter(@PathVariable Long patientId, @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                  @AuthenticationPrincipal Utilisateur moi) {
        protection.verifier(patientId, jeton, moi);
        return dossiers.consulter(patientId);
    }

    @GetMapping("/api/cim10")
    public List<Vues.CodeCim10> rechercherCim10(@RequestParam(defaultValue = "") String q) {
        return dossiers.rechercherCim10(q);
    }

    @PostMapping("/api/dossiers/{patientId}/allergies")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.AllergieVue ajouterAllergie(@PathVariable Long patientId, @RequestBody Demandes.Allergie demande,
                                            @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                            @AuthenticationPrincipal Utilisateur auteur) {
        protection.verifier(patientId, jeton, auteur);
        return dossiers.ajouterAllergie(patientId, demande, auteur);
    }

    @PostMapping("/api/dossiers/{patientId}/allergies/{id}/retirer")
    public Vues.AllergieVue retirerAllergie(@PathVariable Long patientId, @PathVariable Long id,
                                            @RequestBody Demandes.Motif motif,
                                            @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton, @AuthenticationPrincipal Utilisateur moi) {
        protection.verifier(patientId, jeton, moi);
        return dossiers.retirerAllergie(patientId, id, motif);
    }

    @PostMapping("/api/dossiers/{patientId}/antecedents")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.AntecedentVue ajouterAntecedent(@PathVariable Long patientId, @RequestBody Demandes.Antecedent demande,
                                                @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                            @AuthenticationPrincipal Utilisateur auteur) {
        protection.verifier(patientId, jeton, auteur);
        return dossiers.ajouterAntecedent(patientId, demande, auteur);
    }

    @PostMapping("/api/dossiers/{patientId}/antecedents/{id}/retirer")
    public Vues.AntecedentVue retirerAntecedent(@PathVariable Long patientId, @PathVariable Long id,
                                                @RequestBody Demandes.Motif motif,
                                            @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton, @AuthenticationPrincipal Utilisateur moi) {
        protection.verifier(patientId, jeton, moi);
        return dossiers.retirerAntecedent(patientId, id, motif);
    }

    @PostMapping("/api/dossiers/{patientId}/diagnostics")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.DiagnosticVue ajouterDiagnostic(@PathVariable Long patientId, @RequestBody Demandes.Diagnostic demande,
                                                @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton,
                                            @AuthenticationPrincipal Utilisateur auteur) {
        protection.verifier(patientId, jeton, auteur);
        return dossiers.ajouterDiagnostic(patientId, demande, auteur);
    }

    @PostMapping("/api/dossiers/{patientId}/diagnostics/{id}/confirmer")
    public Vues.DiagnosticVue confirmerDiagnostic(@PathVariable Long patientId, @PathVariable Long id,
                                            @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton, @AuthenticationPrincipal Utilisateur moi) {
        protection.verifier(patientId, jeton, moi);
        return dossiers.confirmerDiagnostic(patientId, id);
    }

    @PostMapping("/api/dossiers/{patientId}/diagnostics/{id}/annuler")
    public Vues.DiagnosticVue annulerDiagnostic(@PathVariable Long patientId, @PathVariable Long id,
                                                @RequestBody Demandes.Motif motif,
                                            @RequestHeader(value = ProtectionDossier.ENTETE, required = false) String jeton, @AuthenticationPrincipal Utilisateur moi) {
        protection.verifier(patientId, jeton, moi);
        return dossiers.annulerDiagnostic(patientId, id, motif);
    }
}
