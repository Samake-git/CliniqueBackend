package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.Service.OrganisationLaboratoire;
import Gestion.Clinique.Samake.Service.OrganisationLaboratoire.*;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Bilans, prescription groupée, urgence, délais de rendu, prélèvement par tube et étiquettes. */
@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laboratoire")
public class OrganisationLaboratoireController {
    private final OrganisationLaboratoire organisation;
    private final LaboratoireService labo;
    private final Gestion.Clinique.Samake.Service.AideLaboratoire aide;

    public OrganisationLaboratoireController(OrganisationLaboratoire organisation, LaboratoireService labo,
                                             Gestion.Clinique.Samake.Service.AideLaboratoire aide) {
        this.organisation = organisation;
        this.labo = labo;
        this.aide = aide;
    }

    /** Paramètres connus (unité, type, norme générale), unités, disciplines et échantillons, pour préremplir les formulaires. */
    @GetMapping("/dictionnaire")
    public Gestion.Clinique.Samake.Service.AideLaboratoire.Dictionnaire dictionnaire() { return aide.dictionnaire(); }

    /** Crée les catégories usuelles manquantes (disciplines du laboratoire) et retourne toutes les catégories. */
    @PostMapping("/categories/usuelles")
    public List<Gestion.Clinique.Samake.Model.CategorieAnalyse> categoriesUsuelles() { return aide.categoriesUsuelles(); }

    @GetMapping("/bilans")
    public List<BilanVue> bilans() { return organisation.bilans(); }

    @PostMapping("/bilans")
    @ResponseStatus(HttpStatus.CREATED)
    public BilanVue creer(@RequestBody BilanSaisie saisie) { return organisation.creer(saisie); }

    @PutMapping("/bilans/{id}")
    public BilanVue modifier(@PathVariable long id, @RequestBody BilanSaisie saisie) { return organisation.modifier(id, saisie); }

    @DeleteMapping("/bilans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable long id) { organisation.supprimer(id); }

    @GetMapping("/bilans/suggestions")
    public List<SuggestionBilan> suggestions() { return organisation.suggestions(); }

    @PostMapping("/bilans/suggestions/{code}")
    @ResponseStatus(HttpStatus.CREATED)
    public BilanVue importer(@PathVariable String code) { return organisation.importer(code); }

    @PostMapping("/demandes/lot")
    @ResponseStatus(HttpStatus.CREATED)
    public Prescription prescrire(@RequestBody PrescriptionLot lot, @AuthenticationPrincipal Utilisateur auteur) {
        return organisation.prescrire(lot, auteur);
    }

    @PutMapping("/demandes/{id}/priorite")
    public LaboratoireService.Vue priorite(@PathVariable int id, @RequestBody ChoixPriorite choix, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.changerPriorite(id, choix == null ? null : choix.priorite(), auteur.getId());
    }

    @PostMapping("/demandes/prelever-lot")
    public List<Etiquette> prelever(@RequestBody Lot lot, @AuthenticationPrincipal Utilisateur auteur) {
        return organisation.prelever(lot == null ? null : lot.ids(), auteur.getId());
    }

    @PostMapping("/echantillons/reception")
    public List<LaboratoireService.Vue> recevoir(@RequestBody ReceptionTube reception, @AuthenticationPrincipal Utilisateur auteur) {
        if (reception == null) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Réception invalide.");
        return organisation.recevoir(reception.code(), reception.accepte(), reception.motif(), auteur.getId());
    }

    @GetMapping("/echantillons/{code}")
    public List<LaboratoireService.Vue> tube(@PathVariable String code,
            @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        paillasse(moi);
        return organisation.tube(code);
    }

    @GetMapping("/etiquettes")
    public List<Etiquette> etiquettes(@RequestParam List<Integer> ids,
            @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        paillasse(moi);
        return organisation.etiquettes(ids);
    }

    /** Tubes et étiquettes : postes du laboratoire. Le médecin suit ses demandes depuis leur fiche. */
    private static void paillasse(Gestion.Clinique.Samake.Model.Utilisateur moi) {
        if (LaboratoireService.prescripteurSeul(moi) != null)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "Action réservée au laboratoire.");
    }

    @GetMapping("/delais")
    public TableauDelais delais(@AuthenticationPrincipal Utilisateur lecteur) { return organisation.delais(lecteur); }

    @PutMapping("/types/{id}/delais")
    public TypeAnalyse delais(@PathVariable int id, @RequestBody Delais delais) {
        return organisation.modifierDelais(id, delais == null ? null : delais.routine(), delais == null ? null : delais.urgence());
    }

    public record ChoixPriorite(Analyse.Priorite priorite) {}
    public record Lot(List<Integer> ids) {}
    public record ReceptionTube(String code, boolean accepte, String motif) {}
    public record Delais(Integer routine, Integer urgence) {}
}
