package Gestion.Clinique.Samake.Journal;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.StructureAccess;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

/** Historique d'une fiche (patient, ticket) pour qui peut la lire ; journal complet pour la direction. */
@RestController
@RequestMapping("/api/journal")
@Gestion.Clinique.Samake.config.Acces(Gestion.Clinique.Samake.config.Acces.Perimetre.STRUCTURE)
@Transactional(readOnly = true)
public class JournalController {
    private final JournalActiviteRepository journal;
    private final StructureAccess structures;

    public JournalController(JournalActiviteRepository journal, StructureAccess structures) {
        this.journal = journal;
        this.structures = structures;
    }

    public record Ligne(Long id, java.time.Instant quand, String auteur, String role, String objet, Long objetId, String action, String detail) {
        static Ligne de(JournalActivite j) {
            return new Ligne(j.getId(), j.getQuand(), j.getAuteurNom(), j.getAuteurRole(), j.getObjet(), j.getObjetId(), j.getAction(), j.getDetail());
        }
    }

    public record PageJournal(List<Ligne> lignes, long total, int page, int pages) {}

    @GetMapping("/{objet}/{id}")
    public List<Ligne> historique(@PathVariable String objet, @PathVariable Long id, @AuthenticationPrincipal Utilisateur moi) {
        String o = objet.toUpperCase(java.util.Locale.ROOT);
        Set<String> droits = moi == null ? Set.of() : Set.copyOf(structures.permissions(moi));
        boolean admin = moi != null && moi.getRoleType() != null && "ADMIN".equals(moi.getRoleType().getNom());
        boolean permis = admin || switch (o) {
            case JournalService.PATIENT -> droits.contains("PATIENTS.READ") || droits.contains("ACCUEIL.READ");
            case JournalService.TICKET -> droits.contains("ACCUEIL.READ");
            default -> false;
        };
        if (!permis) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Historique réservé à qui peut lire cette fiche.");
        return journal.findTop200ByObjetAndObjetIdOrderByIdDesc(o, id).stream().map(Ligne::de).toList();
    }

    @GetMapping
    public PageJournal tout(@RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String objet,
                            @AuthenticationPrincipal Utilisateur moi) {
        if (moi == null || moi.getRoleType() == null || !"ADMIN".equals(moi.getRoleType().getNom()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Journal complet réservé à la direction.");
        var demande = PageRequest.of(Math.max(0, page), 50);
        var p = objet == null || objet.isBlank() ? journal.findAllByOrderByIdDesc(demande)
            : journal.findByObjetOrderByIdDesc(objet.toUpperCase(java.util.Locale.ROOT), demande);
        return new PageJournal(p.getContent().stream().map(Ligne::de).toList(), p.getTotalElements(), p.getNumber(), p.getTotalPages());
    }
}
