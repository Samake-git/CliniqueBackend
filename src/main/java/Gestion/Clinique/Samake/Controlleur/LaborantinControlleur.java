package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;

import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.CategorieAnalyse;
import Gestion.Clinique.Samake.Model.ResultatExamen;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.AnalyseService;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.server.ResponseStatusException;
import Gestion.Clinique.Samake.Service.CategorieAnalyseService;
import Gestion.Clinique.Samake.Service.ResultatExamenService;
import Gestion.Clinique.Samake.Service.TypeAnalyseService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laborantin")
public class LaborantinControlleur {

    @Autowired
    private CategorieAnalyseService categorieAnalyseService;

    @Autowired
    private TypeAnalyseService typeAnalyseService;

    @Autowired
    private AnalyseService analyseService;

    @Autowired
    private ResultatExamenService resultatExamenService;

    @Autowired
    private Gestion.Clinique.Samake.Repository.ResultatExamenRepository resultatExamenRepository;



    // Add a new category
    @PostMapping("/CategorieAnalyse/ajouter")
    public ResponseEntity<CategorieAnalyse> addCategorieAnalyse(@RequestBody CategorieAnalyse categorieAnalyse, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        return ResponseEntity.ok(categorieAnalyseService.addCategorieAnalyse(categorieAnalyse));
    }

    // Get all categories
    @GetMapping("/CategorieAnalyse/afficherTous")
    public ResponseEntity<List<CategorieAnalyse>> getAllCategories() {
        return ResponseEntity.ok(categorieAnalyseService.getAllCategories());
    }

    // Get category by ID
    @GetMapping("/CategorieAnalyse/afficher/{id}")
    public ResponseEntity<?> getCategorieAnalyseById(@PathVariable int id) {
        Optional<CategorieAnalyse> categorie = categorieAnalyseService.getCategorieAnalyseById(id);
        if (categorie.isPresent()) {
            return ResponseEntity.ok(categorie.get());
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Le categorie d' analyse avec 'ID " + id + " n'existe pas dans la base de données.");
        }
    }

    // Update a category
    @PutMapping("/CategorieAnalyse/modifier/{id}")
    public ResponseEntity<?> updateCategorieAnalyse(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi,
                                                    @RequestBody CategorieAnalyse updatedCategorieAnalyse) {
        paillasse(moi);
        Optional<CategorieAnalyse> existingCategorie = categorieAnalyseService.getCategorieAnalyseById(id);
        if (existingCategorie.isPresent()) {
            try {
                return ResponseEntity.ok(categorieAnalyseService.updateCategorieAnalyse(id, updatedCategorieAnalyse));
            } catch (ResponseStatusException | DataIntegrityViolationException e) {
                throw e; // la vraie raison du refus, lisible à l'écran
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Le categorie d' analyse avec 'ID " + id + " n'existe pas dans la base de données.");
        }
    }

    // Delete a category
    @DeleteMapping("/CategorieAnalyse/supprimer/{id}")
    public ResponseEntity<?> deleteCategorieAnalyse(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        Optional<CategorieAnalyse> existingCategorie = categorieAnalyseService.getCategorieAnalyseById(id);
        if (existingCategorie.isPresent()) {
            try {
                categorieAnalyseService.deleteCategorieAnalyse(id);
            } catch (ResponseStatusException | DataIntegrityViolationException e) {
                throw e; // la vraie raison du refus, lisible à l'écran
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return ResponseEntity.ok("La catégorie a été supprimée avec succès.");
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Le categorie d' analyse avec 'ID " + id + " n'existe pas dans la base de données.");
        }
    }


    // Endpoint pour créer un nouveau type d'analyse
    @PostMapping("/type-analyses/ajouter")
    public ResponseEntity<TypeAnalyse> createTypeAnalyse(@RequestBody TypeAnalyse typeAnalyse, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        TypeAnalyse createdTypeAnalyse = typeAnalyseService.createTypeAnalyse(typeAnalyse);
        return ResponseEntity.ok(createdTypeAnalyse);
    }

    // Endpoint pour récupérer tous les types d'analyse
    @GetMapping("/type-analyses/AfficherTous")
    public ResponseEntity<List<TypeAnalyse>> getAllTypeAnalyses() {
        List<TypeAnalyse> typeAnalyses = typeAnalyseService.getAllTypeAnalyses();
        return ResponseEntity.ok(typeAnalyses);
    }

    // Endpoint pour récupérer un type d'analyse par ID
    @GetMapping("/type-analyses/afficher/{id}")
    public ResponseEntity<TypeAnalyse> getTypeAnalyseById(@PathVariable int id) {
        Optional<TypeAnalyse> typeAnalyse = typeAnalyseService.getTypeAnalyseById(id);
        return typeAnalyse.map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    // Endpoint pour mettre à jour un type d'analyse par ID
    @PutMapping("/type-analyses/modifier/{id}")
    public ResponseEntity<TypeAnalyse> updateTypeAnalyse(@PathVariable int id, @RequestBody TypeAnalyse updatedTypeAnalyse, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        try {
            TypeAnalyse updated = typeAnalyseService.updateTypeAnalyse(id, updatedTypeAnalyse);
            return ResponseEntity.ok(updated);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // Endpoint pour supprimer un type d'analyse par ID
    @DeleteMapping("/type-analyses/supprimer/{id}")
    public ResponseEntity<Void> deleteTypeAnalyse(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        typeAnalyseService.deleteTypeAnalyse(id);
        return ResponseEntity.noContent().build();
    }




    // Endpoint pour afficher les analyse qui ont l'etat en attente
    @GetMapping("/analyses/en-attente")
    public ResponseEntity<Long> getAnalysesEnAttente() {
        long nombreAnalysesEnAttente = analyseService.getAnalysesEnAttente();
        return new ResponseEntity<>(nombreAnalysesEnAttente, HttpStatus.OK);
    }

    // Endpoint pour afficher les analyse qui ont l'etat traiter
    @GetMapping("/analyses/traiter")
    public ResponseEntity<Long> getAnalysesTraitees() {
        long nombreAnalysesTraitees = analyseService.getAnalysesTraitees();
        return new ResponseEntity<>(nombreAnalysesTraitees, HttpStatus.OK);
    }

    // Endpoint pour afficher le total d'analyse
    @GetMapping("/analyses/total")
    public ResponseEntity<Long> getTotalAnalyses() {
        long totalAnalyses = analyseService.getTotalAnalyses();
        return new ResponseEntity<>(totalAnalyses, HttpStatus.OK);
    }


    // Endpoint pour créer un nouveau résultat d'examen
    @PostMapping("/resultats-examens/ajouter")
    public ResponseEntity<ResultatExamen> createResultatExamen(@RequestBody ResultatExamen resultatExamen, @AuthenticationPrincipal Utilisateur moi) throws Exception {
        paillasse(moi);
        ResultatExamen createdResultat = resultatExamenService.createResultatExamen(resultatExamen);
        return ResponseEntity.ok(createdResultat);
    }

    // Endpoint pour récupérer tous les résultats d'examen
    @GetMapping("/resultats-examens/afficherTous")
    public ResponseEntity<List<ResultatExamen>> getAllResultats(@AuthenticationPrincipal Utilisateur moi) {
        List<ResultatExamen> resultats = resultatExamenService.getAllResultats().stream()
                .filter(r -> r.getAnalyse() != null ? LaboratoireService.peutLireAnalyse(r.getAnalyse(), moi) : LaboratoireService.prescripteurSeul(moi) == null)
                .toList();
        return ResponseEntity.ok(resultats);
    }

    @GetMapping("/resultats-examens/page")
    public Gestion.Clinique.Samake.DTO.PageResultat<ResultatExamen> pageResultats(@RequestParam(defaultValue = "") String q,
                                                                         @RequestParam(defaultValue = "0") int page,
                                                                         @RequestParam(defaultValue = "25") int taille,
                                                                         @AuthenticationPrincipal Utilisateur moi) {
        return Gestion.Clinique.Samake.DTO.PageResultat.de(resultatExamenRepository.rechercher(
                Gestion.Clinique.Samake.DTO.PageResultat.motif(q), LaboratoireService.prescripteurSeul(moi),
                Gestion.Clinique.Samake.DTO.PageResultat.demande(page, taille, org.springframework.data.domain.Sort.by("id").descending())));
    }

    // Endpoint pour récupérer un résultat d'examen par ID
    @GetMapping("/resultats-examens/afficher/{id}")
    public ResponseEntity<ResultatExamen> getResultatById(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) {
        Optional<ResultatExamen> resultat = resultatExamenService.getResultatById(id)
                .filter(r -> r.getAnalyse() != null ? LaboratoireService.peutLireAnalyse(r.getAnalyse(), moi) : LaboratoireService.prescripteurSeul(moi) == null);
        return resultat.map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    // Endpoint pour mettre à jour un résultat d'examen
    @PutMapping("/resultats-examens/modifier/{id}")
    public ResponseEntity<ResultatExamen> updateResultatExamen(@PathVariable int id, @RequestBody ResultatExamen updatedResultat, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        try {
            ResultatExamen updated = resultatExamenService.updateResultatExamen(id, updatedResultat);
            return ResponseEntity.ok(updated);
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            throw e; // la vraie raison du refus, lisible à l'écran
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // Endpoint pour supprimer un résultat d'examen
    @DeleteMapping("/resultats-examens/supprimer/{id}")
    public ResponseEntity<Void> deleteResultatExamen(@PathVariable int id, @AuthenticationPrincipal Utilisateur moi) {
        paillasse(moi);
        resultatExamenService.deleteResultatExamen(id);
        return ResponseEntity.noContent().build();
    }









    /** Paramétrage et saisie hors circuit : réservés au laboratoire, jamais au médecin prescripteur. */
    private static void paillasse(Utilisateur moi) {
        if (LaboratoireService.prescripteurSeul(moi) != null)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Action réservée au laboratoire.");
    }
}
