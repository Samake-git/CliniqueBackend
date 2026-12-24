package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Depense.Depense.ModePaiement;
import Gestion.Clinique.Samake.Depense.Depense.Statut;
import Gestion.Clinique.Samake.Depense.DepenseService;
import Gestion.Clinique.Samake.Depense.DepenseService.DemandePaiement;
import Gestion.Clinique.Samake.Depense.DepenseService.Motif;
import Gestion.Clinique.Samake.Depense.DepenseService.VueDepense;
import Gestion.Clinique.Samake.Model.Utilisateur;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/**
 * Décision sur une dépense : valider, rejeter (avec motif) ou payer (avec mode de paiement). Mêmes droits et mêmes
 * règles que l'écran Dépenses (DEPENSES.VALIDER / DEPENSES.PAYER, on ne valide pas sa propre dépense…). Sans numéro,
 * l'assistant propose les dépenses qui attendent cette décision.
 */
@Component
@RequiredArgsConstructor
public class ParcoursDecisionDepense implements Parcours {
    enum Decision { VALIDER, REJETER, PAYER }

    private static final int PROPOSITIONS_MAX = 10;
    private final Gestion.Clinique.Samake.Numerotation.Numeros numeros;
    private final DepenseService depenses;

    @Override public Intention intention() { return Intention.DECIDE_DEPENSE; }

    @Override public boolean autorise(Contexte u) { return u.peut(null, "DEPENSES.VALIDER", "DEPENSES.PAYER"); }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (texte != null && !(e != null && e.suspect())) lire(s, texte, e);
        s.attente = null;
        Decision decision = s.valeur("decision");
        if (decision == null) {
            List<Option> options = new ArrayList<>();
            if (u.peut(null, "DEPENSES.VALIDER")) {
                options.add(new Option("Valider une dépense", Decision.VALIDER));
                options.add(new Option("Rejeter une dépense", Decision.REJETER));
            }
            if (u.peut(null, "DEPENSES.PAYER")) options.add(new Option("Payer une dépense", Decision.PAYER));
            return choix(s, "decision", "Que voulez-vous faire ?", options);
        }
        if (!permis(decision, u))
            return Reponse.simple(Etat.REFUSE, intention(), "Votre rôle ne permet pas de " + verbe(decision) + " une dépense.");
        if (s.valeur("depenseId") == null) {
            Statut attendu = decision == Decision.PAYER ? Statut.VALIDEE : Statut.A_VALIDER;
            List<VueDepense> enAttente = depenses.parStatut(attendu);
            if (enAttente.isEmpty())
                return Reponse.simple(Etat.TERMINE, intention(), decision == Decision.PAYER ? "Aucune dépense n'attend de paiement."
                    : "Aucune dépense n'attend de validation.");
            List<Option> options = enAttente.stream().limit(PROPOSITIONS_MAX)
                .map(d -> new Option(d.numero() + " · " + d.libelle() + " · " + d.montant() + " FCFA", d)).toList();
            return choix(s, "depense", "Quelle dépense voulez-vous " + verbe(decision) + " ?", options);
        }
        if (decision == Decision.REJETER && s.valeur("motif") == null) {
            s.attente = "motif";
            return Reponse.simple(Etat.QUESTION, intention(), "Pour quel motif la rejetez-vous ? (il sera montré au demandeur)");
        }
        if (decision == Decision.PAYER && s.valeur("mode") == null) {
            List<Option> modes = List.of(new Option("Espèces", ModePaiement.ESPECES), new Option("Mobile Money", ModePaiement.MOBILE_MONEY),
                new Option("Chèque", ModePaiement.CHEQUE), new Option("Virement", ModePaiement.VIREMENT), new Option("Carte", ModePaiement.CARTE));
            return choix(s, "mode", "Comment est-elle payée ?", modes);
        }
        if (decision == Decision.PAYER && s.valeur("mode") != ModePaiement.ESPECES && s.valeur("reference") == null) {
            s.attente = "reference";
            return Reponse.simple(Etat.QUESTION, intention(), "Quelle est la référence du paiement (n° de chèque, de virement ou de transaction) ?");
        }
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("dépense", s.valeur("depenseLibelle"));
        resume.put("décision", verbe(decision));
        if (s.valeur("motif") != null) resume.put("motif", s.valeur("motif"));
        if (s.valeur("mode") != null) resume.put("mode", s.<ModePaiement>valeur("mode").name().replace('_', ' ').toLowerCase(Locale.ROOT));
        if (s.valeur("reference") != null) resume.put("référence", s.valeur("reference"));
        return new Reponse(Etat.CONFIRMATION, intention(), null,
            Character.toUpperCase(verbe(decision).charAt(0)) + verbe(decision).substring(1) + " la dépense " + s.valeur("depenseLibelle") + " ?",
            List.of(), s.jeton, resume, null);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        switch (Objects.toString(s.champChoix, "")) {
            case "decision" -> s.valeurs.put("decision", choisie.valeur());
            case "depense" -> retenir(s, (VueDepense) choisie.valeur());
            case "mode" -> s.valeurs.put("mode", choisie.valeur());
            default -> { }
        }
        s.champChoix = null;
        s.options = List.of();
        s.etape = Etape.COLLECTE;
        return avancer(s, null, null, u);
    }

    @Override
    public Reponse executer(Session s, Contexte u) {
        if (!(SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Utilisateur auteur))
            return Reponse.simple(Etat.REFUSE, intention(), "Session invalide.");
        Decision decision = s.valeur("decision");
        if (!permis(decision, u)) return Reponse.simple(Etat.REFUSE, intention(), "Vos droits ne permettent plus cette action.");
        long id = s.valeur("depenseId");
        try {
            VueDepense d = switch (decision) {
                case VALIDER -> depenses.valider(id, auteur);
                case REJETER -> depenses.rejeter(id, new Motif(s.valeur("motif")), auteur);
                case PAYER -> depenses.payer(id, new DemandePaiement(s.valeur("mode"), s.valeur("reference")), auteur);
            };
            String fait = switch (decision) { case VALIDER -> "validée"; case REJETER -> "rejetée"; case PAYER -> "payée"; };
            return new Reponse(Etat.TERMINE, intention(), null, "Dépense " + d.numero() + " " + fait + ".", List.of(), null,
                Map.of("depense", d.numero(), "depenseId", d.id(), "statut", d.statut().name()), "/depenses?depense=" + d.id());
        } catch (ResponseStatusException ex) {
            return Reponse.simple(Etat.REFUSE, intention(), ex.getReason() == null ? "Action refusée." : ex.getReason());
        }
    }

    private void lire(Session s, String texte, Entites e) {
        String plat = TexteNormalise.plat(texte);
        if (s.valeur("decision") == null) {
            if (plat.matches(".*\\b(rejet\\w*|refus\\w*)\\b.*")) s.valeurs.put("decision", Decision.REJETER);
            else if (plat.matches(".*\\b(pay\\w*|paie\\w*|regl\\w*|decaiss\\w*)\\b.*")) s.valeurs.put("decision", Decision.PAYER);
            else if (plat.matches(".*\\b(valid\\w*|approuv\\w*|accept\\w*|autoris\\w*)\\b.*")) s.valeurs.put("decision", Decision.VALIDER);
        }
        if (s.valeur("depenseId") == null && e != null && e.depenseId() != null) {
            try { retenir(s, depenses.detail(numeros.depense(e.depenseId(), e.depenseAnnee()))); } catch (RuntimeException introuvable) { s.valeurs.put("introuvable", true); }
        }
        if (s.valeur("mode") == null) {
            if (plat.matches(".*\\b(espece\\w*|cash|liquide)\\b.*")) s.valeurs.put("mode", ModePaiement.ESPECES);
            else if (plat.matches(".*\\b(orange money|mobile money|moov money|wave|om)\\b.*")) s.valeurs.put("mode", ModePaiement.MOBILE_MONEY);
            else if (plat.matches(".*\\bcheque\\b.*")) s.valeurs.put("mode", ModePaiement.CHEQUE);
            else if (plat.matches(".*\\bvirement\\b.*")) s.valeurs.put("mode", ModePaiement.VIREMENT);
        }
        if ("motif".equals(s.attente) && texte.length() >= 3 && texte.length() <= 300) s.valeurs.put("motif", texte.strip());
        if ("reference".equals(s.attente) && texte.matches("[\\p{L}0-9 /\\-.#]{2,80}")) s.valeurs.put("reference", texte.strip());
    }

    private static void retenir(Session s, VueDepense d) {
        s.valeurs.put("depenseId", d.id());
        s.valeurs.put("depenseLibelle", d.numero() + " (" + d.libelle() + ", " + d.montant() + " FCFA)");
    }

    private Reponse choix(Session s, String champ, String question, List<Option> options) {
        s.options = options;
        s.champChoix = champ;
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, question, s.vues(), null, Map.of(), null);
    }

    private static boolean permis(Decision d, Contexte u) {
        return d == Decision.PAYER ? u.peut(null, "DEPENSES.PAYER") : u.peut(null, "DEPENSES.VALIDER");
    }

    private static String verbe(Decision d) {
        return switch (d) { case VALIDER -> "valider"; case REJETER -> "rejeter"; case PAYER -> "payer"; };
    }
}
