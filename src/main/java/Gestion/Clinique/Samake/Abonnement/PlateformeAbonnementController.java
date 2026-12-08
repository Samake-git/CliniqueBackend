package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Suivi de la facturation des abonnements par l'opérateur de la plateforme. */
@Acces(Acces.Perimetre.PLATEFORME)
@RestController
@RequestMapping("/api/plateforme/abonnements")
@RequiredArgsConstructor
public class PlateformeAbonnementController {
    private final FactureAbonnementRepository factures;
    private final PaiementAbonnementRepository paiements;
    private final StructureRepository structures;
    private final AbonnementService abonnements;
    private final PaiementAbonnementService reglements;
    private final EcheancierAbonnement echeancier;
    private final ReglesAbonnement regles;
    private final ConsommationService consommations;

    @GetMapping("/factures")
    @Transactional(readOnly = true)
    public List<Vues.FactureResume> factures(@AuthenticationPrincipal Utilisateur principal,
                                             @RequestParam(required = false) FactureAbonnement.Statut statut,
                                             @RequestParam(required = false) Long structureId) {
        verifier(principal);
        List<FactureAbonnement> liste = structureId != null ? factures.findByStructureIdOrderByIdDesc(structureId)
            : statut != null ? factures.findTop200ByStatutOrderByIdDesc(statut) : factures.findTop200ByOrderByIdDesc();
        // Seulement les structures présentes dans la page, en une requête.
        Map<Long, String> noms = structures.findAllById(liste.stream().map(FactureAbonnement::getStructureId).collect(Collectors.toSet()))
            .stream().collect(Collectors.toMap(Structure::getId, Structure::getNom));
        return liste.stream().filter(f -> statut == null || f.getStatut() == statut)
            .map(f -> abonnements.resume(f, noms.get(f.getStructureId()))).toList();
    }

    @GetMapping("/factures/{id}")
    @Transactional(readOnly = true)
    public Vues.FactureDetail facture(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        verifier(principal);
        return abonnements.detail(factures.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable.")));
    }

    /** Paiements reçus mais non appliqués (montant différent, facture déjà réglée) : à régulariser. */
    @GetMapping("/anomalies")
    @Transactional(readOnly = true)
    public List<Vues.Paiement> anomalies(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        return paiements.findTop200ByAnomalieIsNotNullOrderByIdDesc().stream().map(AbonnementService::vuePaiement).toList();
    }

    @GetMapping("/structures/{id}")
    public Vues.Abonnement abonnement(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        verifier(principal);
        return abonnements.vue(id);
    }

    @GetMapping("/structures/{id}/consommation")
    public Vues.Consommation consommation(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                          @RequestParam(required = false) String mois) {
        abonnement(principal, id);
        return consommations.releve(id, AbonnementController.mois(mois));
    }

    @PostMapping("/factures/{id}/reglements")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.Paiement enregistrer(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                     @RequestBody Reglement demande) {
        verifier(principal);
        if (demande == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return reglements.enregistrerReglement(id, demande.moyen(), demande.montant(), demande.reference(), principal.getEmail());
    }

    @PostMapping("/factures/{id}/annulation")
    @Transactional
    public Vues.FactureResume annuler(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                      @RequestBody Annulation demande) {
        verifier(principal);
        if (demande == null || demande.motif() == null || demande.motif().isBlank() || demande.motif().length() > 255)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Motif d’annulation requis (255 caractères maximum).");
        FactureAbonnement facture = factures.verrouiller(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
        if (paiements.existsByFactureIdAndStatut(id, PaiementAbonnement.Statut.EN_ATTENTE))
            throw AbonnementService.conflit("Un paiement est en cours de validation sur cette facture.");
        abonnements.annulerFacture(facture, demande.motif().trim() + " (Keneyaso)");
        return abonnements.resume(facture, structures.findById(facture.getStructureId()).map(Structure::getNom).orElse(null));
    }

    /** Lance immédiatement les tâches du jour (renouvellements, rappels, résiliations). Idempotent. */
    @PostMapping("/echeances")
    public Vues.RapportEcheances echeances(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        return echeancier.executer(regles.aujourdhui());
    }

    private static void verifier(Utilisateur principal) {
        if (!(principal instanceof PlatformPrincipal)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    public record Reglement(PaiementAbonnement.Moyen moyen, Long montant, String reference) {}
    public record Annulation(String motif) {}
}
