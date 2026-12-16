package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Model.ModuleStructure;

import java.time.Instant;
import java.util.*;

/** Types échangés par l'assistant : requête, réponse, contexte d'appel et état d'une conversation. */
public final class Dialogue {
    private Dialogue() {}

    public enum Action { ENVOYER, CHOISIR, CONFIRMER, ANNULER }

    /** Corps de {@code POST /api/assistant/message}. Les identifiants internes ne transitent jamais par le client. */
    public record Demande(String message, Action action, Integer choix, String jeton) {
        public Action actionOuDefaut() { return action == null ? Action.ENVOYER : action; }
    }

    public enum Etat { QUESTION, CHOIX, CONFIRMATION, TERMINE, ANNULE, INCOMPRIS, REFUSE, EXPIRE }

    public record OptionVue(int numero, String libelle) {}

    public record Reponse(Etat etat, Intention intention, Double confiance, String message, List<OptionVue> options,
                          String jetonConfirmation, Map<String, Object> resultat, String lien) {
        public static Reponse simple(Etat etat, Intention intention, String message) {
            return new Reponse(etat, intention, null, message, List.of(), null, Map.of(), null);
        }
        public Reponse avecConfiance(Double c) {
            return new Reponse(etat, intention, c, message, options, jetonConfirmation, resultat, lien);
        }
    }

    /** Qui appelle, vérifié côté serveur à partir du jeton d'authentification et de la base. */
    public record Contexte(long utilisateurId, String role, long structureId, Set<String> permissions, Set<ModuleStructure> modulesActifs) {
        public boolean admin() { return "ADMIN".equals(role); }

        /** Vrai si l'utilisateur est administrateur ou possède l'une des permissions, et que le module est actif. */
        public boolean peut(ModuleStructure module, String... codes) {
            if (module != null && !modulesActifs.contains(module)) return false;
            if (admin()) return true;
            return Arrays.stream(codes).anyMatch(permissions::contains);
        }

        public String cle() { return structureId + ":" + utilisateurId; }
    }

    /** Un choix proposé : la valeur reste sur le serveur, le client ne renvoie que le numéro. */
    public record Option(String libelle, Object valeur) {}

    public enum Etape { COLLECTE, CHOIX, CONFIRMATION }

    /** Conversation en cours d'un utilisateur, en mémoire seulement, détruite à l'expiration ou à la fin. */
    public static final class Session {
        final String cle;
        Intention intention;
        Etape etape = Etape.COLLECTE;
        final Map<String, Object> valeurs = new HashMap<>();
        List<Option> options = List.of();
        String champChoix;
        String jeton;
        /** Champ libre attendu (« patient », « nom »…) : la réponse sert de valeur, on ne change pas de sujet sans le dire. */
        String attente;
        /** Demandé par un parcours : passer à un autre parcours en gardant les valeurs données (ex. patient inconnu → l'enregistrer). */
        Intention bascule;
        final Map<String, Object> valeursBascule = new HashMap<>();
        /** Après exécution réussie : parcours à reprendre avec ces valeurs (ex. patient enregistré → son ticket). */
        Intention suite;
        final Map<String, Object> valeursSuite = new HashMap<>();
        volatile Instant expireLe;
        int tours;

        Session(String cle, Intention intention, Instant expireLe) {
            this.cle = cle;
            this.intention = intention;
            this.expireLe = expireLe;
        }

        @SuppressWarnings("unchecked")
        <T> T valeur(String nom) { return (T) valeurs.get(nom); }

        boolean expiree(Instant maintenant) { return !maintenant.isBefore(expireLe); }

        List<OptionVue> vues() {
            List<OptionVue> vues = new ArrayList<>();
            for (int i = 0; i < options.size(); i++) vues.add(new OptionVue(i + 1, options.get(i).libelle()));
            return vues;
        }
    }
}
