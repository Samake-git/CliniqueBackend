package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Diagnostic;
import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Question;
import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Audit conversationnel (direction seulement) : les points vérifiables sont lus dans la base, puis l'assistant pose
 * les questions déclaratives une par une (oui / non / je ne sais pas). « Voir le résultat » arrête à tout moment :
 * les questions sans réponse restent non évaluées, jamais comptées comme conformes.
 */
@Component
@RequiredArgsConstructor
public class ParcoursAudit implements Parcours {
    private static final String FIN = "FIN";

    private final CollecteurAudit collecteur;
    private final ClinicAuditEngine moteur;

    @Override public Intention intention() { return Intention.CLINIC_AUDIT; }

    @Override public boolean autorise(Contexte u) { return u.admin(); }

    @Override public boolean sensible() { return false; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (s.valeur("donnees") == null) {
            DonneesAudit donnees = collecteur.collecter();
            s.valeurs.put("donnees", donnees);
            s.valeurs.put("questions", moteur.questions(donnees));
            s.valeurs.put("reponses", new HashMap<String, EntityExtractor.Reponse>());
            s.valeurs.put("index", 0);
        } else if (e != null && e.reponse() != null) {
            return enregistrer(s, e.reponse());
        }
        return suivante(s);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        if (FIN.equals(choisie.valeur())) return resultat(s);
        return enregistrer(s, (EntityExtractor.Reponse) choisie.valeur());
    }

    private Reponse enregistrer(Session s, EntityExtractor.Reponse reponse) {
        List<Question> questions = s.valeur("questions");
        int index = s.valeur("index");
        if (index < questions.size()) {
            Map<String, EntityExtractor.Reponse> reponses = s.valeur("reponses");
            reponses.put(questions.get(index).code(), reponse);
            s.valeurs.put("index", index + 1);
        }
        return suivante(s);
    }

    private Reponse suivante(Session s) {
        List<Question> questions = s.valeur("questions");
        int index = s.valeur("index");
        if (index >= questions.size()) return resultat(s);
        Question q = questions.get(index);
        s.options = List.of(new Option("Oui", EntityExtractor.Reponse.OUI), new Option("Non", EntityExtractor.Reponse.NON),
            new Option("Je ne sais pas", EntityExtractor.Reponse.NE_SAIT_PAS), new Option("Voir le résultat maintenant", FIN));
        s.champChoix = "reponse";
        s.etape = Etape.CHOIX;
        String prefixe = index == 0 ? "J'ai vérifié les données de la plateforme. Il reste " + questions.size()
            + " questions sur la qualité des soins. " : "";
        return new Reponse(Etat.CHOIX, intention(), null,
            prefixe + "Question " + (index + 1) + "/" + questions.size() + " — " + q.domaine() + " : " + q.texte(),
            s.vues(), null, Map.of("question", index + 1, "total", questions.size()), null);
    }

    private Reponse resultat(Session s) {
        Diagnostic d = moteur.evaluer(s.valeur("donnees"), s.valeur("reponses"));
        StringBuilder m = new StringBuilder();
        if (d.score() == null) m.append("Aucun point n'a pu être évalué.");
        else m.append("Score : ").append(d.score()).append("/100 (").append(d.niveau()).append("), sur ").append(d.couverture())
            .append(" % des points. ").append(d.ecarts()).append(" écart(s) à corriger.");
        if (!d.actionsPrioritaires().isEmpty()) m.append(" Priorité : ").append(d.actionsPrioritaires().get(0).action());
        return new Reponse(Etat.TERMINE, intention(), null, m.toString(), List.of(), null, Map.of("diagnostic", d), "/assistant");
    }
}
