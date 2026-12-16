package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;

/**
 * Un parcours métier guidé. La {@link WorkflowStateMachine} gère les transitions communes (choix, confirmation,
 * annulation, expiration) ; le parcours ne décide que de son contenu. {@link #executer} n'est appelé qu'après
 * une confirmation explicite portant le bon jeton, et seulement si {@link #sensible()} est vrai.
 */
public interface Parcours {
    Intention intention();

    /** Contrôle d'accès vérifié à l'entrée du parcours ET de nouveau juste avant {@link #executer}. */
    boolean autorise(Contexte u);

    /** Vrai si le parcours écrit des données : il passe alors obligatoirement par une confirmation. */
    boolean sensible();

    /** Fait avancer la collecte. {@code texte} est le message assaini (ou {@code null} après un choix). */
    Reponse avancer(Session s, String texte, Entites e, Contexte u);

    /** Enregistre le choix fait parmi les options proposées, puis continue. */
    Reponse choisir(Session s, Option choisie, Contexte u);

    default Reponse executer(Session s, Contexte u) {
        throw new IllegalStateException("Ce parcours n'exécute aucune action.");
    }
}
