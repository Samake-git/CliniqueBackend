package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Depense.DepenseService.*;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.Acces;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/** Dépenses de la structure : socle commun à tous les types de structures, sans module payant. */
@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
@RestController
@RequestMapping("/api/depenses")
public class DepenseController {
    private final DepenseService service;

    public DepenseController(DepenseService service) { this.service = service; }

    @GetMapping
    public Pagee rechercher(@RequestParam(required = false) Depense.Statut statut, @RequestParam(required = false) Long categorie,
                            @RequestParam(required = false) String service,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                            @RequestParam(defaultValue = "") String recherche, @RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "50") int taille) {
        return this.service.rechercher(statut, categorie, service, du, au, recherche, page, taille);
    }

    @GetMapping("/tableau")
    public TableauDeBord tableau(@RequestParam(required = false) String mois) {
        return service.tableau(mois == null || mois.isBlank() ? null : YearMonth.parse(mois));
    }

    @GetMapping("/a-valider")
    public List<VueDepense> aValider() { return service.parStatut(Depense.Statut.A_VALIDER); }

    @GetMapping("/a-payer")
    public List<VueDepense> aPayer() { return service.parStatut(Depense.Statut.VALIDEE); }

    @GetMapping("/services")
    public List<String> services() { return DepenseService.SERVICES; }

    @GetMapping("/{id}")
    public VueDepense detail(@PathVariable Long id) { return service.detail(id); }

    @PostMapping
    public VueDepense creer(@RequestBody DemandeDepense demande, @AuthenticationPrincipal Utilisateur auteur) {
        return service.creer(demande, auteur);
    }

    @PutMapping("/{id}")
    public VueDepense modifier(@PathVariable Long id, @RequestBody DemandeDepense demande, @AuthenticationPrincipal Utilisateur auteur) {
        return service.modifier(id, demande, auteur, direction(auteur));
    }

    @PostMapping(path = "/{id}/justificatif", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VueDepense joindre(@PathVariable Long id, @RequestParam("fichier") MultipartFile fichier, @AuthenticationPrincipal Utilisateur auteur) {
        return service.joindre(id, fichier, auteur, direction(auteur));
    }

    @GetMapping("/{id}/justificatif")
    public ResponseEntity<byte[]> justificatif(@PathVariable Long id) {
        Fichier f = service.justificatif(id);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(f.type()))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(f.nom(), StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "sandbox")
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=600")
            .body(f.contenu());
    }

    @PostMapping("/{id}/valider")
    public VueDepense valider(@PathVariable Long id, @AuthenticationPrincipal Utilisateur auteur) { return service.valider(id, auteur); }

    @PostMapping("/{id}/rejeter")
    public VueDepense rejeter(@PathVariable Long id, @RequestBody Motif motif, @AuthenticationPrincipal Utilisateur auteur) {
        return service.rejeter(id, motif, auteur);
    }

    @PostMapping("/{id}/payer")
    public VueDepense payer(@PathVariable Long id, @RequestBody DemandePaiement demande, @AuthenticationPrincipal Utilisateur auteur) {
        return service.payer(id, demande, auteur);
    }

    @PostMapping("/{id}/annuler")
    public VueDepense annuler(@PathVariable Long id, @RequestBody Motif motif, @AuthenticationPrincipal Utilisateur auteur) {
        return service.annuler(id, motif, DepenseService.estAdmin(auteur));
    }

    @GetMapping("/categories")
    public List<VueCategorie> categories() { return service.categories(); }

    @PostMapping("/categories")
    public VueCategorie creerCategorie(@RequestBody DemandeCategorie demande) { return service.creerCategorie(demande); }

    @PutMapping("/categories/{id}")
    public VueCategorie modifierCategorie(@PathVariable Long id, @RequestBody DemandeCategorie demande) { return service.modifierCategorie(id, demande); }

    @GetMapping("/fournisseurs")
    public List<VueFournisseur> fournisseurs() { return service.fournisseurs(); }

    @PostMapping("/fournisseurs")
    public VueFournisseur creerFournisseur(@RequestBody DemandeFournisseur demande) { return service.creerFournisseur(demande); }

    @PutMapping("/fournisseurs/{id}")
    public VueFournisseur modifierFournisseur(@PathVariable Long id, @RequestBody DemandeFournisseur demande) {
        return service.modifierFournisseur(id, demande);
    }

    @GetMapping("/recurrentes")
    public List<VueRecurrente> recurrentes() { return service.recurrentes(); }

    @PostMapping("/recurrentes")
    public VueRecurrente creerRecurrente(@RequestBody DemandeRecurrente demande) { return service.creerRecurrente(demande); }

    @PutMapping("/recurrentes/{id}")
    public VueRecurrente modifierRecurrente(@PathVariable Long id, @RequestBody DemandeRecurrente demande) {
        return service.modifierRecurrente(id, demande);
    }

    @PostMapping("/recurrentes/{id}/enregistrer")
    public VueDepense enregistrer(@PathVariable Long id, @AuthenticationPrincipal Utilisateur auteur) {
        return service.enregistrerRecurrente(id, auteur);
    }

    @GetMapping("/parametres")
    public Parametres parametres() { return service.parametres(); }

    @PutMapping("/parametres")
    public Parametres fixerParametres(@RequestBody Parametres demande) { return service.fixerParametres(demande); }

    /** La direction : l'administrateur ou qui a le droit de valider les dépenses. */
    private static boolean direction(Utilisateur u) {
        return u.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "DEPENSES.VALIDER".equals(a.getAuthority()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, java.time.format.DateTimeParseException.class})
    public ProblemDetail illisible(Exception exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
