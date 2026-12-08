package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Model.Facture.Ligne;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.Service.FacturationService.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@ModuleRequis(ModuleStructure.ACCUEIL)
@RestController
@RequestMapping("/api/caisse/tickets")
public class CaisseController {
    private final FacturationService facturation;

    public CaisseController(FacturationService facturation) {
        this.facturation = facturation;
    }

    @GetMapping
    public ResponseEntity<List<Visite>> rechercher(
            @RequestParam(defaultValue = "") String recherche, @RequestParam(defaultValue = "0") int page) {
        var resultat = facturation.rechercher(recherche, page);
        return ResponseEntity.ok()
                .header("X-Has-Next-Page", Boolean.toString(resultat.hasNext())).body(resultat.getContent());
    }

    @GetMapping("/{ticketId}")
    public Dossier consulter(@PathVariable Long ticketId) {
        return facturation.consulter(ticketId);
    }

    @ModuleRequis({ModuleStructure.LABORATOIRE, ModuleStructure.ACCUEIL})
    @GetMapping("/{ticketId}/analyses")
    public List<Ligne> analyses(@PathVariable Long ticketId) {
        return facturation.analysesFacturables(ticketId);
    }

    @ModuleRequis({ModuleStructure.LABORATOIRE, ModuleStructure.ACCUEIL})
    @PostMapping("/{ticketId}/facture/analyses/{analyseId}")
    public VueFacture ajouterAnalyse(@PathVariable Long ticketId, @PathVariable int analyseId) {
        return facturation.ajouterAnalyse(ticketId, analyseId);
    }

    @PostMapping("/{ticketId}/facture")
    public VueFacture ouvrir(@PathVariable Long ticketId) {
        return facturation.ouvrir(ticketId);
    }

    @PostMapping("/{ticketId}/facture/lignes")
    public VueFacture ajouterLigne(@PathVariable Long ticketId, @RequestBody DemandeLigne demande) {
        return facturation.ajouterLigne(ticketId, demande);
    }

    @PostMapping("/{ticketId}/facture/lignes/{position}/retirer")
    public VueFacture retirerLigne(@PathVariable Long ticketId, @PathVariable int position, @RequestBody DemandeLigne attendue) {
        return facturation.supprimerLigne(ticketId, position, attendue);
    }

    @PostMapping("/{ticketId}/facture/paiements")
    public VueFacture encaisser(@PathVariable Long ticketId, @RequestBody Encaissement demande,
                                @AuthenticationPrincipal Utilisateur caissier) {
        return facturation.encaisser(ticketId, demande, caissier.getId());
    }

    @PostMapping("/{ticketId}/facture/paiements/{reglementId}/annuler")
    public VueFacture annuler(@PathVariable Long ticketId, @PathVariable Long reglementId,
                              @RequestBody Annulation demande, @AuthenticationPrincipal Utilisateur caissier) {
        return facturation.annuler(ticketId, reglementId, demande, caissier.getId());
    }
}
