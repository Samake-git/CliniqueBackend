package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.CatalogueFonctions.Trouvee;
import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/** « Comment… ? », « Où… ? » : indique l'écran et la marche à suivre, selon les droits de la personne. Lecture seule. */
@Component
@RequiredArgsConstructor
public class ParcoursAide implements Parcours {
    private final CatalogueFonctions catalogue;

    @Override public Intention intention() { return Intention.HELP; }

    @Override public boolean autorise(Contexte u) { return true; }

    @Override public boolean sensible() { return false; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        Reponse r = repondre(texte, u);
        return r != null ? r : Reponse.simple(Etat.TERMINE, intention(),
            "Je ne connais pas encore cette fonction. Décrivez ce que vous voulez faire avec d'autres mots, "
            + "par exemple « comment encaisser un paiement ? ».");
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) { return avancer(s, null, null, u); }

    /** La fonction la plus probable et accessible à cette personne, ou {@code null}. */
    CatalogueFonctions.Fonction principale(String texte, Contexte u) {
        if (texte == null) return null;
        return catalogue.chercher(texte, u, 3).stream().filter(Trouvee::accessible).map(Trouvee::fonction).findFirst().orElse(null);
    }

    /** Réponse d'aide, ou {@code null} si rien dans l'application ne ressemble à la demande. */
    Reponse repondre(String texte, Contexte u) {
        if (texte == null) return null;
        List<Trouvee> trouvees = catalogue.chercher(texte, u, 3);
        if (trouvees.isEmpty()) return null;
        List<Map<String, Object>> fonctions = new ArrayList<>();
        Trouvee premiere = null;
        for (Trouvee t : trouvees) {
            Map<String, Object> vue = new LinkedHashMap<>();
            vue.put("titre", t.fonction().titre());
            vue.put("explication", t.accessible() ? t.fonction().explication()
                : "Cette fonction existe, mais votre compte n'y a pas accès (ou le service n'est pas activé). Demandez-le à la direction.");
            vue.put("lien", t.accessible() ? t.fonction().lien() : null);
            fonctions.add(vue);
            if (premiere == null && t.accessible()) premiere = t;
        }
        String message = premiere != null
            ? (trouvees.size() > 1 ? "Voici où le faire dans l'application (la première réponse est la plus probable) :"
                : "Voici où le faire dans l'application :")
            : "Cette fonction existe, mais votre compte n'y a pas accès. Demandez à la direction de vous donner le droit nécessaire.";
        return new Reponse(Etat.TERMINE, intention(), null, message, List.of(), null, Map.of("fonctions", fonctions),
            premiere != null ? premiere.fonction().lien() : null);
    }
}
