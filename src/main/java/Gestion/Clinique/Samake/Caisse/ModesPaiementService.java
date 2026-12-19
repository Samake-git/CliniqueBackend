package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Model.Utilisateur;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

/**
 * Les moyens de paiement que la structure accepte à sa caisse. Tant qu'elle n'en a défini aucun, la caisse propose
 * les quatre familles par défaut (espèces, mobile money, carte, virement), comme avant.
 */
@Service
public class ModesPaiementService {
    public static final int MAX = 20;
    private final ModePaiementStructureRepository modes;
    private final JournalService journal;

    public ModesPaiementService(ModePaiementStructureRepository modes, JournalService journal) {
        this.modes = modes;
        this.journal = journal;
    }

    public record Vue(Long id, Mode famille, String libelle, String titulaire, String numero, String instructions,
                      boolean referenceObligatoire, boolean actif, int ordre, Instant modifieLe, String modifiePar) {}

    public record Saisie(Mode famille, String libelle, String titulaire, String numero, String instructions,
                         Boolean referenceObligatoire, Boolean actif, Integer ordre) {}

    /** Ce que la caisse propose : les moyens actifs de la structure, sinon les familles par défaut (id null). */
    @Transactional(readOnly = true)
    public List<Vue> pourLaCaisse() {
        var actifs = modes.findByActifTrueOrderByOrdreAscIdAsc();
        if (actifs.isEmpty()) return defauts();
        return actifs.stream().map(ModesPaiementService::vue).toList();
    }

    @Transactional(readOnly = true)
    public List<Vue> tous() { return modes.findAllByOrderByOrdreAscIdAsc().stream().map(ModesPaiementService::vue).toList(); }

    @Transactional
    public Vue enregistrer(Long id, Saisie s, Utilisateur auteur) {
        if (s == null || s.famille() == null) throw requete("Choisissez la famille du moyen de paiement.");
        String libelle = texte(s.libelle(), 60, "Donnez un nom au moyen de paiement (60 caractères au maximum).", true);
        ModePaiementStructure m;
        if (id == null) {
            if (modes.count() >= MAX) throw requete("Vous avez atteint le maximum de " + MAX + " moyens de paiement.");
            m = new ModePaiementStructure();
        } else {
            m = modes.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moyen de paiement introuvable."));
        }
        boolean doublon = modes.findAll().stream().anyMatch(x -> !x.getId().equals(id) && x.getLibelle().equalsIgnoreCase(libelle));
        if (doublon) throw requete("Un moyen de paiement porte déjà ce nom.");
        boolean actifAvant = id != null && m.isActif();
        long actifs = modes.countByActifTrue(); // avant toute modification (la requête provoquerait un flush)
        m.setFamille(s.famille());
        m.setLibelle(libelle);
        m.setTitulaire(texte(s.titulaire(), 120, "Bénéficiaire trop long (120 caractères au maximum).", false));
        m.setNumero(texte(s.numero(), 120, "Numéro ou compte trop long (120 caractères au maximum).", false));
        m.setInstructions(texte(s.instructions(), 1000, "Consignes trop longues (1 000 caractères au maximum).", false));
        // Mobile money et virement : la référence de la transaction est toujours exigée (contrôle et rapprochement).
        boolean exigee = s.famille() == Mode.MOBILE_MONEY || s.famille() == Mode.VIREMENT;
        m.setReferenceObligatoire(exigee || (s.famille() != Mode.ESPECES && Boolean.TRUE.equals(s.referenceObligatoire())));
        m.setActif(s.actif() == null || s.actif());
        if (id != null && actifAvant && !m.isActif() && actifs <= 1)
            throw requete("Gardez au moins un moyen de paiement actif pour que la caisse puisse encaisser.");
        m.setOrdre(s.ordre() == null ? (id == null ? (int) modes.count() : m.getOrdre()) : Math.max(0, Math.min(999, s.ordre())));
        m.setModifieLe(Instant.now());
        m.setModifiePar(JournalService.nom(auteur));
        m = modes.save(m);
        journal.tracer(JournalService.COMPTE, m.getId(), id == null ? "MODE_PAIEMENT_AJOUTE" : "MODE_PAIEMENT_MODIFIE",
                m.getLibelle() + " (" + m.getFamille() + (m.isActif() ? "" : ", désactivé") + ")");
        return vue(m);
    }

    /** Ordre d'affichage à la caisse, dans l'ordre des identifiants reçus. */
    @Transactional
    public List<Vue> ordonner(List<Long> ids) {
        if (ids == null) throw requete("Ordre invalide.");
        for (int i = 0; i < ids.size(); i++) {
            int rang = i;
            modes.findById(ids.get(i)).ifPresent(m -> m.setOrdre(rang));
        }
        return tous();
    }

    /** Moyen choisi au moment d'encaisser : il doit exister, être actif et appartenir à la famille annoncée. */
    @Transactional(readOnly = true)
    public ModePaiementStructure pourEncaisser(Long id, Mode famille) {
        ModePaiementStructure m = modes.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Moyen de paiement inconnu. Actualisez la page."));
        if (!m.isActif()) throw requete("Ce moyen de paiement n’est plus accepté. Choisissez-en un autre.");
        if (famille != null && m.getFamille() != famille) throw requete("Le moyen de paiement ne correspond pas au mode choisi.");
        return m;
    }

    public static String libelleFamille(Mode m) {
        return switch (m) {
            case ESPECES -> "Espèces";
            case MOBILE_MONEY -> "Mobile Money";
            case CARTE -> "Carte bancaire";
            case VIREMENT -> "Virement";
        };
    }

    private static List<Vue> defauts() {
        return List.of(
            new Vue(null, Mode.ESPECES, "Espèces", null, null, null, false, true, 0, null, null),
            new Vue(null, Mode.MOBILE_MONEY, "Mobile Money", null, null, null, true, true, 1, null, null),
            new Vue(null, Mode.CARTE, "Carte bancaire", null, null, null, false, true, 2, null, null),
            new Vue(null, Mode.VIREMENT, "Virement", null, null, null, true, true, 3, null, null));
    }

    static Vue vue(ModePaiementStructure m) {
        return new Vue(m.getId(), m.getFamille(), m.getLibelle(), m.getTitulaire(), m.getNumero(), m.getInstructions(),
                m.isReferenceObligatoire(), m.isActif(), m.getOrdre(), m.getModifieLe(), m.getModifiePar());
    }

    private static String texte(String valeur, int max, String message, boolean requis) {
        String t = valeur == null ? "" : valeur.strip();
        if (t.isEmpty()) {
            if (requis) throw requete(message);
            return null;
        }
        if (t.length() > max) throw requete(message);
        return t;
    }

    private static ResponseStatusException requete(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
