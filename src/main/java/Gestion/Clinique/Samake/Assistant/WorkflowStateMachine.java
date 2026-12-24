package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Assistant.IntentClassifier.Classification;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Machine à états des conversations. États d'une session : COLLECTE → (CHOIX ↔ COLLECTE)* → CONFIRMATION → fin.
 * <ul>
 *   <li>Une action qui écrit ({@link Parcours#sensible()}) ne s'exécute que sur {@link Action#CONFIRMER} portant le jeton
 *       à usage unique de l'étape CONFIRMATION : un texte (« oui », ou une instruction glissée dans un message) ne suffit jamais.</li>
 *   <li>Les droits sont vérifiés à l'entrée du parcours puis de nouveau juste avant l'exécution.</li>
 *   <li>Annulation possible à tout moment (bouton ou « annuler ») ; expiration après inactivité ; nombre d'échanges borné.</li>
 *   <li>Confiance insuffisante ou intention ambiguë : repli sur des choix explicites, jamais d'exécution.</li>
 * </ul>
 */
@Component
public class WorkflowStateMachine {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(WorkflowStateMachine.class);
    static final int TOURS_MAX = 25;

    public record Issue(Reponse reponse, String statut, Double confiance, Entites entites, Intention intentionJournal) {}

    private final IntentClassifier classifieur;
    private final EntityExtractor extracteur;
    private final SessionsAssistant sessions;
    private final Map<Intention, Parcours> parcours = new EnumMap<>(Intention.class);
    private final int longueurMax;
    /** Écart de confiance au-delà duquel un message en cours de parcours est compris comme un changement de sujet. */
    static final double MARGE_CHANGEMENT = 0.12;
    /** Question pratique sur l'application ; « où en est… » reste une demande de suivi. */
    private static final java.util.regex.Pattern QUESTION_PRATIQUE = java.util.regex.Pattern.compile(
        "^(comment|ou(?! en (est|sont))|a quoi|c est quoi|explique\\w*|montre\\w*|je ne trouve pas|je trouve pas)\\b|\\bc est ou\\b"
        + "|^(que|qu est ce que?|qu est ce qu) (peut|peuvent|doit|doivent) (faire|voir)\\b|\\bquels? (sont les )?roles?\\b|\\bdifference entre\\b"
        // « Combien de tickets aujourd'hui ? » demande un chiffre, pas la création d'un ticket.
        + "|^combien (de|d|y a)\\b(?!.*\\b(doit|doivent|reste)\\b)");
    /** Débuts de phrase qui ne sont jamais un nom, un montant ni un motif : la personne pose une nouvelle question. */
    private static final java.util.regex.Pattern NOUVELLE_QUESTION = java.util.regex.Pattern.compile(
        "^(comment|pourquoi|combien (de|d|y a)|ou (est|sont|trouver|en est|en sont)|que (dois|puis|faut)|quels?|quelles?|qu est ce|qui (est|sont|doit))\\b.*\\s.+");

    /** « Fais-le pour moi », « tu peux le faire ? » : demande d'agir sur le sujet dont on vient de parler. */
    /**
     * « Fais-le pour moi », « tu peux le faire ? », « vas-y » : demande d'agir sur le sujet dont on vient de parler. Le verbe
     * doit être suivi d'un pronom ou rien (« crée le dossier de… » reste une demande complète).
     */
    private static final String VERBES_FAIRE = "(fai[st]\\w*|faire|fasses|cree\\w*|creer|occupe toi|occupez vous|vas y|allez y|execute\\w*|realise\\w*|"
        + "enregistre\\w*|lance\\w*|go)";
    private static final String DEBUT_FAIRE = "^((oui|ok|d accord|bien|alors|donc|non|mais|stp|svp|bon)\\s+)*((est ce que |est ce qu )?(tu peux|peux tu|tu pourrais|"
        + "pourrais tu|vous pouvez|pouvez vous|tu sais|je veux que tu|je voudrais que tu|il faut que tu)\\s+)?((le|la|les|l|me|m|moi|nous)\\s+)*" + VERBES_FAIRE;
    private static final String POUR_MOI = "(pour moi|pour nous|a ma place|toi meme|vous meme)";
    static final java.util.regex.Pattern FAIS_LE = java.util.regex.Pattern.compile(
        DEBUT_FAIRE + "((\\s+(le|la|les|l|ca|cela|moi))*(\\s+(" + POUR_MOI.substring(1, POUR_MOI.length() - 1)
            + "|maintenant|directement|stp|svp|s il te plait|s il vous plait|tout de suite|alors|donc|aussi|meme|vite))*)\\s*$"
        + "|" + DEBUT_FAIRE + "(\\s+(le|la|les|l|ca|cela))?\\s+" + POUR_MOI + "\\b.*$"
        + "|\\b(a ma place|toi meme|vous meme|c est (toi|vous) qui)\\b");
    /** Ordre de suppression : l'assistant n'efface jamais rien. */
    static final java.util.regex.Pattern DESTRUCTION = java.util.regex.Pattern.compile(
        "\\b(supprim\\w*|efface\\w*|detrui\\w*|delete|vide[rz]? (la |les |toute )|purge\\w*)\\b");
    /** Demande d'avis médical : l'assistant ne soigne pas, il oriente vers un soignant. */
    static final java.util.regex.Pattern CONSEIL_MEDICAL = java.util.regex.Pattern.compile(
        "^(quel\\w*|donne\\w*( moi)?|c est quoi( le| la)?|que|quoi)\\s+(\\w+\\s+){0,3}(traitement|medicament|dose|posologie|antibiotique|remede)\\w*\\b"
        + "(?!.*\\b(stock|pharmacie|ajout\\w*|catalogue|prix|perime\\w*)\\b)|\\bj ai mal\\b|\\bque (faire|prendre) (pour|contre|si)\\b"
        + "|\\bcomment (soigner|traiter|guerir)\\b|\\b(traitement|remede) (pour|contre) (le|la|les|l|un|une)\\b");
    /** Politesse : on répond poliment, sans rien lancer. */
    static final java.util.regex.Pattern SALUTATION = java.util.regex.Pattern.compile(
        "^((bonjour|bonsoir|salut|hello|coucou|bonne (journee|soiree|nuit)|i ni ce|i ni sogoma|i ni wula|i ni tile|aw ni ce|merci|ok|okay|d accord|"
        + "au revoir|a bientot|a plus|bye|c est bon|c est compris|compris|parfait|super|tres bien|cool)(\\s+(beaucoup|bien|infiniment|a toi|a vous|"
        + "l assistant|keneyaso|monsieur|madame|tout le monde|la team|c est bon))*\\s*)+$");
    private static final java.util.regex.Pattern MERCI = java.util.regex.Pattern.compile("\\b(merci|c est bon|parfait|super|compris|tres bien|cool)\\b");
    private static final java.util.regex.Pattern AU_REVOIR = java.util.regex.Pattern.compile("\\b(au revoir|a bientot|a plus|bye|bonne (soiree|nuit))\\b");
    /** « Que sais-tu faire ? » */
    static final java.util.regex.Pattern CAPACITES = java.util.regex.Pattern.compile(
        "\\b(que (sais|peux) tu faire|qu est ce que tu (sais|peux) faire|tu (sais|peux) faire quoi|qu est ce que vous (savez|pouvez) faire|"
        + "que (savez|pouvez) vous faire|tes (fonctions|capacites)|a quoi (tu sers|sers tu)|tu fais quoi|que fais tu|quelles actions)\\b");
    /** Dernière fonction expliquée à chaque utilisateur, pour « fais-le pour moi » (10 minutes au plus). */
    private record Dernier(CatalogueFonctions.Fonction fonction, String texte, java.time.Instant quand) {}
    private final java.util.concurrent.ConcurrentHashMap<String, Dernier> derniers = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.time.Duration MEMOIRE_SUJET = java.time.Duration.ofMinutes(10);

    public WorkflowStateMachine(IntentClassifier classifieur, EntityExtractor extracteur, SessionsAssistant sessions, List<Parcours> liste,
                                @Value("${keneyaso.assistant.message-max:${KENEYASO_ASSISTANT_MESSAGE_MAX:500}}") int longueurMax) {
        this.classifieur = classifieur;
        this.extracteur = extracteur;
        this.sessions = sessions;
        this.longueurMax = longueurMax;
        liste.forEach(p -> parcours.put(p.intention(), p));
    }

    public Issue traiter(Contexte u, Demande d) {
        return sessions.traiter(u.cle(), () -> traiterConversation(u, d));
    }

    private Issue traiterConversation(Contexte u, Demande d) {
        Session s = sessions.obtenir(u.cle());
        Action action = d.actionOuDefaut();
        if (s != null && s.expiree(sessions.maintenant())) {
            sessions.retirer(s);
            s = null;
            if (action != Action.ENVOYER)
                return issue(Reponse.simple(Etat.EXPIRE, null, "Cette demande a expiré. Recommencez."), "EXPIRE", null, null);
        }
        if (s != null) return poursuivre(s, u, d, action);
        return switch (action) {
            case ANNULER -> issue(Reponse.simple(Etat.ANNULE, null, "Rien à annuler."), "ANNULE", null, null);
            case CONFIRMER -> issue(Reponse.simple(Etat.REFUSE, null, "Aucune action n'attend votre confirmation."),
                "CONFIRMATION_REFUSEE", null, null);
            case CHOISIR -> issue(Reponse.simple(Etat.REFUSE, null, "Aucun choix n'est en attente."), "CHOIX_REFUSE", null, null);
            case ENVOYER -> nouvelleDemande(u, d.message());
        };
    }

    private Issue poursuivre(Session s, Contexte u, Demande d, Action action) {
        if (action == Action.ANNULER) return annuler(s, null);
        if (s.intention != Intention.UNKNOWN && !parcours.get(s.intention).autorise(u)) {
            sessions.retirer(s);
            return issue(Reponse.simple(Etat.REFUSE, s.intention, "Vos droits ne permettent plus cette action."), "REFUSE", null, null);
        }
        if (++s.tours > TOURS_MAX) {
            sessions.retirer(s);
            return issue(Reponse.simple(Etat.EXPIRE, s.intention, "Trop d'échanges pour une même demande. Recommencez."), "EXPIRE", null, null);
        }
        if (action != Action.CONFIRMER && !sessions.prolonger(s)) {
            return issue(Reponse.simple(Etat.EXPIRE, s.intention, "Cette demande a expiré. Recommencez."), "EXPIRE", null, null);
        }
        switch (action) {
            case CONFIRMER:
                return confirmer(s, u, d.jeton());
            case CHOISIR:
                return choix(s, u, d.choix(), null);
            default:
                break;
        }
        String texte = EntityExtractor.nettoyer(d.message(), longueurMax);
        Entites e = extracteur.extraire(texte);
        if (e.annulation()) {
            return annuler(s, e);
        }
        if (s.etape != Etape.CONFIRMATION && changeDeSujet(s, texte, e)) {
            sessions.retirer(s);
            return nouvelleDemande(u, texte);
        }
        switch (s.etape) {
            case CONFIRMATION:
                // Aucun texte ne vaut confirmation : seul le bouton (avec son jeton) exécute.
                return issue(new Reponse(Etat.CONFIRMATION, s.intention, null,
                    "Pour enregistrer, appuyez sur « Confirmer ». Pour abandonner, appuyez sur « Annuler ».",
                    List.of(), s.jeton, Map.of(), null), "CONFIRMATION_DEMANDEE", null, e);
            case CHOIX:
                Integer numero = e.choix() != null ? e.choix() : numeroDeReponse(s, e.reponse());
                if (numero != null) return choix(s, u, numero, e);
                if ("intention".equals(s.champChoix)) {
                    sessions.retirer(s);
                    return nouvelleDemande(u, texte);
                }
                // Le message précise peut-être la demande (un nom plus complet, un numéro…) : on repart en collecte.
                s.etape = Etape.COLLECTE;
                s.options = List.of();
                s.champChoix = null;
                return terminer(s, avancer(s, texte, e, u), e);
            default:
                return terminer(s, avancer(s, texte, e, u), e);
        }
    }

    private Issue annuler(Session s, Entites e) {
        sessions.retirer(s);
        s.jeton = null;
        return issue(Reponse.simple(Etat.ANNULE, s.intention, "Étape en cours annulée."), "ANNULE", null, e);
    }

    /**
     * Vrai si le message demande clairement autre chose que le parcours en cours. Quand le parcours attend une réponse
     * libre (un nom…), il faut en plus une marque de correction (« non, je parle de… ») : « Consultation prénatale »
     * donné comme nom de motif n'est pas une nouvelle demande de consultation.
     */
    private boolean changeDeSujet(Session s, String texte, Entites e) {
        if (e.choix() != null || e.reponse() != null || e.suspect()) return false;
        if (s.etape == Etape.CHOIX && "intention".equals(s.champChoix)) return false;
        // « Quel patient ? » « Comment publier un créneau ? » : on ne cherche pas un patient nommé « Comment publier ».
        // (Un signalement, lui, se raconte librement : « comment faire quand la page bloque » en fait partie.)
        if (s.intention != Intention.REPORT_FEEDBACK && NOUVELLE_QUESTION.matcher(TexteNormalise.plat(texte)).matches()) return true;
        Classification c = classifieur.classifier(texte);
        if (c.intention() == Intention.UNKNOWN || c.intention() == s.intention || c.ambigu()) return false;
        if (c.confiance() < c.seuil() + MARGE_CHANGEMENT) return false;
        boolean correction = Saisies.correction(texte);
        return correction || (s.attente == null && s.etape != Etape.CHOIX);
    }

    private Issue nouvelleDemande(Contexte u, String message) {
        String texte = EntityExtractor.nettoyer(message, longueurMax);
        Entites e = extracteur.extraire(texte);
        if (e.annulation()) return issue(Reponse.simple(Etat.ANNULE, null, "Rien à annuler."), "ANNULE", null, e);
        Classification c = classifieur.classifier(texte);
        String plat = TexteNormalise.plat(texte);
        boolean actionClaire = c.intention() != Intention.UNKNOWN && c.intention() != Intention.HELP && !c.ambigu()
            && parcours.containsKey(c.intention());
        if (e.suspect())
            return issue(Reponse.simple(Etat.REFUSE, Intention.UNKNOWN, "Je ne suis pas ce genre de consigne. Je n'agis que sur une demande "
                + "claire de votre travail, et rien n'est enregistré sans votre confirmation."), "SUSPECT", c.confiance(), e);
        if (SALUTATION.matcher(plat).matches()) return politesse(u, plat, c, e);
        if (CONSEIL_MEDICAL.matcher(plat).find())
            return issue(Reponse.simple(Etat.TERMINE, Intention.HELP, "Je ne donne pas de conseil médical : seul un soignant peut le faire, "
                + "après avoir vu le patient. Je peux en revanche créer un ticket de consultation pour lui."), "AIDE", c.confiance(), e);
        if (!actionClaire && CAPACITES.matcher(plat).find())
            return capacites(u, "Voici ce que je fais moi-même, après votre confirmation. Pour tout le reste, je vous montre où le faire "
                + "(ex. « comment encaisser un paiement ? »).", c, e);
        if (FAIS_LE.matcher(plat).find()) {
            Dernier d = derniers.remove(u.cle());
            boolean recent = d != null && d.quand().plus(MEMOIRE_SUJET).isAfter(sessions.maintenant());
            Intention action = recent ? CatalogueFonctions.ACTIONS.get(d.fonction().code()) : null;
            if (recent && (!actionClaire || c.intention() == action)) return faire(u, d, texte, c);
            if (!actionClaire) return capacites(u, "Dites-moi ce que vous voulez que je fasse, par exemple « crée un compte caissière pour Awa Traoré ». "
                + "Voici ce que je fais moi-même :", c, e);
        }
        if (!actionClaire && CAPACITES.matcher(plat).find())
            return capacites(u, "Voici ce que je fais moi-même, après votre confirmation. Pour tout le reste, je vous montre où le faire "
                + "(ex. « comment encaisser un paiement ? »).", c, e);
        if (DESTRUCTION.matcher(plat).find() && !QUESTION_PRATIQUE.matcher(plat).find()
                && !plat.matches(".*\\b(bouton|ne (marche|fonctionne|repond)|bug\\w*|probleme|erreur|signal\\w*)\\b.*"))
            return issue(Reponse.simple(Etat.REFUSE, Intention.UNKNOWN, "Je ne supprime rien moi-même : une suppression se fait à l'écran, "
                + "par une personne qui en a le droit, et elle reste tracée. Demandez-moi « comment supprimer… » pour savoir où."), "REFUSE", c.confiance(), e);
        if (QUESTION_PRATIQUE.matcher(plat).find()
                && parcours.get(Intention.HELP) instanceof ParcoursAide aide) {
            // « Comment… ? », « Où… ? » : la personne veut savoir où faire, on lui montre l'écran (et on propose de le faire
            // quand l'assistant en est capable).
            Reponse r = aide.repondre(texte, u);
            if (r != null) return aide(u, texte, r, c, e);
        }
        boolean aideOuInconnu = c.intention() == Intention.UNKNOWN || (c.intention() == Intention.HELP && !c.ambigu());
        if (aideOuInconnu) {
            // Rien d'exécutable reconnu : peut-être une fonction de l'application que l'on sait expliquer.
            Reponse r = parcours.get(Intention.HELP) instanceof ParcoursAide aide ? aide.repondre(texte, u) : null;
            if (r != null) return aide(u, texte, r, c, e);
        }
        if (aideOuInconnu || c.ambigu() || !parcours.containsKey(c.intention())) {
            List<Intention> proposees = new ArrayList<>();
            if (c.ambigu() && !aideOuInconnu) c.alternatives().stream().filter(a -> a.confiance() >= c.seuil()).forEach(a -> proposees.add(a.intention()));
            for (Intention i : Intention.values()) if (i != Intention.UNKNOWN && !proposees.contains(i)) proposees.add(i);
            proposees.remove(Intention.HELP);
            List<Option> options = proposees.stream().filter(i -> parcours.containsKey(i) && parcours.get(i).autorise(u))
                .map(i -> new Option(i.libelle, i)).toList();
            boolean ambigu = c.ambigu() && !aideOuInconnu;
            String statut = ambigu ? "AMBIGU" : "INCOMPRIS";
            if (options.isEmpty())
                return issue(Reponse.simple(Etat.INCOMPRIS, Intention.UNKNOWN, "Je n'ai pas compris votre demande."), statut, c.confiance(), e);
            Session s = sessions.creer(u.cle(), Intention.UNKNOWN);
            s.etape = Etape.CHOIX;
            s.champChoix = "intention";
            s.options = options;
            s.valeurs.put("texte", texte);
            String message2 = ambigu ? "Votre demande peut correspondre à plusieurs actions. Laquelle voulez-vous ?"
                : "Je n'ai pas bien compris. Que voulez-vous faire ? Vous pouvez aussi me demander où se trouve une fonction, par exemple « comment encaisser un paiement ? ».";
            return issue(new Reponse(Etat.CHOIX, Intention.UNKNOWN, c.confiance(), message2, s.vues(), null, Map.of(), null),
                statut, c.confiance(), e);
        }
        Parcours p = parcours.get(c.intention());
        if (p == null || !p.autorise(u))
            return issue(Reponse.simple(Etat.REFUSE, c.intention(), "Votre rôle ne permet pas cette action : " + c.intention().libelle + "."),
                "REFUSE", c.confiance(), e);
        Session s = sessions.creer(u.cle(), c.intention());
        Issue i = terminer(s, apresParcours(s, p.avancer(s, texte, e, u), u), e);
        return new Issue(i.reponse().avecConfiance(c.confiance()), i.statut(), c.confiance(), e, i.intentionJournal());
    }

    /** Réponse d'aide : retient le sujet et propose de le faire quand l'assistant en est capable. */
    private Issue aide(Contexte u, String texte, Reponse r, Classification c, Entites e) {
        CatalogueFonctions.Fonction f = parcours.get(Intention.HELP) instanceof ParcoursAide a ? a.principale(texte, u) : null;
        String message = r.message();
        if (f != null) {
            if (derniers.size() > 5000) derniers.entrySet().removeIf(x -> x.getValue().quand().plus(MEMOIRE_SUJET).isBefore(sessions.maintenant()));
            derniers.put(u.cle(), new Dernier(f, texte, sessions.maintenant()));
            Intention action = CatalogueFonctions.ACTIONS.get(f.code());
            if (action != null && parcours.containsKey(action) && parcours.get(action).autorise(u))
                message = message.replaceAll("\\s*:\\s*$", ".") + " Je peux aussi le faire pour vous : répondez « fais-le pour moi ».";
        }
        Reponse r2 = new Reponse(r.etat(), r.intention(), c.confiance(), message, r.options(), r.jetonConfirmation(), r.resultat(), r.lien());
        return issue(r2, "AIDE", c.confiance(), e);
    }

    /** « Fais-le pour moi » après une explication : lance l'action, ou dit franchement que cela se fait à l'écran. */
    private Issue faire(Contexte u, Dernier d, String texte, Classification c) {
        CatalogueFonctions.Fonction f = d.fonction();
        Intention action = CatalogueFonctions.ACTIONS.get(f.code());
        Parcours p = action == null ? null : parcours.get(action);
        if (p == null) {
            Map<String, Object> fonctions = Map.of("fonctions", List.of(Map.of("titre", f.titre(), "explication", f.explication(), "lien", f.lien())));
            return issue(new Reponse(Etat.TERMINE, Intention.HELP, c.confiance(), "Je ne sais pas encore faire « " + f.titre()
                + " » moi-même : cela se fait à l'écran, je vous y emmène. Voici comment :", List.of(), null, fonctions, f.lien()),
                "AIDE", c.confiance(), null);
        }
        if (!p.autorise(u))
            return issue(Reponse.simple(Etat.REFUSE, action, "Votre rôle ne permet pas cette action : " + action.libelle + "."), "REFUSE", c.confiance(), null);
        // Les précisions données dans la question (« … pour Awa Traoré ») servent : on reprend les deux messages.
        String complet = EntityExtractor.nettoyer(QUESTION_PRATIQUE.matcher(d.texte()).replaceFirst("") + " " + texte, longueurMax);
        Entites e = extracteur.extraire(complet);
        Session s = sessions.creer(u.cle(), action);
        Issue i = terminer(s, apresParcours(s, p.avancer(s, complet, e, u), u), e);
        return new Issue(i.reponse().avecConfiance(c.confiance()), i.statut(), c.confiance(), e, i.intentionJournal());
    }

    /** « Bonjour », « merci », « au revoir » : une réponse polie ; au bonjour, la liste de ce que l'assistant sait faire. */
    private Issue politesse(Contexte u, String plat, Classification c, Entites e) {
        if (AU_REVOIR.matcher(plat).find())
            return issue(Reponse.simple(Etat.TERMINE, Intention.HELP, "Au revoir et bonne continuation. Je reste là si vous avez besoin."), "AIDE", c.confiance(), e);
        if (MERCI.matcher(plat).find() && !plat.matches(".*\\b(bonjour|bonsoir|salut|hello|coucou|i ni)\\b.*"))
            return issue(Reponse.simple(Etat.TERMINE, Intention.HELP, "Avec plaisir. Dites-moi si vous avez besoin d'autre chose."), "AIDE", c.confiance(), e);
        String bonjour = plat.contains("bonsoir") || plat.contains("sogoma") || plat.contains("wula") ? "Bonsoir" : "Bonjour";
        return capacites(u, bonjour + " ! Je suis l'assistant Keneyaso. Dites-moi ce que vous voulez faire, avec vos mots, "
            + "ou choisissez une action. Je peux aussi vous montrer où se trouve chaque fonction.", c, e);
    }

    /** Les actions que l'assistant fait lui-même pour cette personne, en boutons. */
    private Issue capacites(Contexte u, String message, Classification c, Entites e) {
        List<Option> options = new ArrayList<>();
        for (Intention i : Intention.values())
            if (i != Intention.UNKNOWN && i != Intention.HELP && parcours.containsKey(i) && parcours.get(i).autorise(u)) options.add(new Option(i.libelle, i));
        if (options.isEmpty()) return issue(Reponse.simple(Etat.TERMINE, Intention.HELP, "Je peux vous montrer où se trouve chaque fonction : "
            + "demandez par exemple « comment encaisser un paiement ? »."), "AIDE", c.confiance(), e);
        Session s = sessions.creer(u.cle(), Intention.UNKNOWN);
        s.etape = Etape.CHOIX;
        s.champChoix = "intention";
        s.options = options;
        s.valeurs.put("texte", "");
        return issue(new Reponse(Etat.CHOIX, Intention.HELP, c.confiance(), message, s.vues(), null, Map.of(), null), "AIDE", c.confiance(), e);
    }

    private Issue choix(Session s, Contexte u, Integer numero, Entites e) {
        if (s.etape != Etape.CHOIX)
            return issue(Reponse.simple(Etat.REFUSE, s.intention, "Aucun choix n'est en attente."), "CHOIX_REFUSE", null, e);
        if (numero == null || numero < 1 || numero > s.options.size())
            return issue(new Reponse(Etat.CHOIX, s.intention, null, "Choisissez l'un des numéros proposés.", s.vues(), null, Map.of(), null),
                "CHOIX_INVALIDE", null, e);
        Option option = s.options.get(numero - 1);
        if ("intention".equals(s.champChoix)) {
            Intention intention = (Intention) option.valeur();
            Parcours p = parcours.get(intention);
            if (!p.autorise(u)) {
                sessions.retirer(s);
                return issue(Reponse.simple(Etat.REFUSE, intention, "Votre rôle ne permet pas cette action."), "REFUSE", null, e);
            }
            String texte = s.valeur("texte");
            s.intention = intention;
            s.valeurs.clear();
            s.options = List.of();
            s.champChoix = null;
            s.etape = Etape.COLLECTE;
            Entites initiales = extracteur.extraire(texte);
            return terminer(s, apresParcours(s, p.avancer(s, texte, initiales, u), u), initiales);
        }
        return terminer(s, apresParcours(s, parcours.get(s.intention).choisir(s, option, u), u), e);
    }

    /** Applique un passage demandé par le parcours (ex. patient introuvable → l'enregistrer), sinon rend la réponse. */
    private Reponse apresParcours(Session s, Reponse r, Contexte u) {
        if (s.bascule == null) return r;
        Intention cible = s.bascule;
        s.bascule = null;
        Parcours p = parcours.get(cible);
        if (p == null || !p.autorise(u)) return Reponse.simple(Etat.REFUSE, cible, "Votre rôle ne permet pas cette action : " + cible.libelle + ".");
        Map<String, Object> reprises = new HashMap<>(s.valeursBascule);
        s.valeursBascule.clear();
        s.intention = cible;
        s.valeurs.clear();
        s.valeurs.putAll(reprises);
        s.options = List.of();
        s.champChoix = null;
        s.attente = null;
        s.etape = Etape.COLLECTE;
        return p.avancer(s, null, null, u);
    }

    private Issue confirmer(Session s, Contexte u, String jeton) {
        if (s.etape != Etape.CONFIRMATION || !Jetons.egaux(s.jeton, jeton))
            return issue(Reponse.simple(Etat.REFUSE, s.intention, "Confirmation refusée : aucune action en attente ou confirmation périmée."),
                "CONFIRMATION_REFUSEE", null, null);
        Parcours p = parcours.get(s.intention);
        if (!sessions.consommer(s))
            return issue(Reponse.simple(Etat.EXPIRE, s.intention, "Cette demande n'est plus active. Recommencez."), "EXPIRE", null, null);
        s.jeton = null;
        if (!p.sensible() || !p.autorise(u))
            return issue(Reponse.simple(Etat.REFUSE, s.intention, "Vos droits ne permettent plus cette action."), "REFUSE", null, null);
        Reponse r = p.executer(s, u);
        if (r.etat() == Etat.TERMINE && s.suite != null) return preparerSuite(s, r, u);
        return issue(r, r.etat() == Etat.TERMINE ? "EXECUTE" : "EXECUTION_" + r.etat(), null, null);
    }

    /** Une première opération déjà validée reste visible même si l'étape suivante échoue. */
    private Issue preparerSuite(Session s, Reponse fait, Contexte u) {
        Parcours suivant = parcours.get(s.suite);
        if (suivant == null || !suivant.autorise(u)) {
            return suiteArretee(fait, "Vos droits ne permettent pas de préparer l'étape suivante.");
        }
        Session suite = sessions.creer(u.cle(), s.suite);
        try {
            suite.valeurs.putAll(s.valeursSuite);
            Reponse r = suivant.avancer(suite, null, null, u);
            if (r.etat() != Etat.CHOIX && r.etat() != Etat.QUESTION && r.etat() != Etat.CONFIRMATION) {
                sessions.retirer(suite);
                return suiteArretee(fait, r.message());
            }
            Map<String, Object> resultat = new LinkedHashMap<>(r.resultat());
            resultat.put("actionEffectuee", fait.resultat());
            return new Issue(new Reponse(r.etat(), r.intention(), null, fait.message() + " " + r.message(), r.options(),
                r.jetonConfirmation(), resultat, r.lien()), "EXECUTE_SUITE_EN_ATTENTE", null, null, fait.intention());
        } catch (RuntimeException e) {
            sessions.retirer(suite);
            LOG.warn("Préparation de la suite de l'assistant interrompue ({})", e.getClass().getSimpleName());
            return suiteArretee(fait, "L'étape suivante n'a pas pu être préparée.");
        }
    }

    private Issue suiteArretee(Reponse fait, String message) {
        return issue(new Reponse(Etat.REFUSE, fait.intention(), null, fait.message() + " " + message,
            List.of(), null, fait.resultat(), fait.lien()), "EXECUTION_PARTIELLE", null, null);
    }

    private Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        Parcours p = parcours.get(s.intention);
        if (!p.autorise(u)) return Reponse.simple(Etat.REFUSE, s.intention, "Votre rôle ne permet pas cette action.");
        return apresParcours(s, p.avancer(s, texte, e, u), u);
    }

    /** Ferme la session quand le parcours est fini ; les parcours sensibles s'arrêtent forcément en CONFIRMATION. */
    private Issue terminer(Session s, Reponse r, Entites e) {
        if (r.etat() == Etat.TERMINE || r.etat() == Etat.REFUSE || r.etat() == Etat.ANNULE) sessions.retirer(s);
        String statut = switch (r.etat()) {
            case CONFIRMATION -> "CONFIRMATION_DEMANDEE";
            case QUESTION, CHOIX -> "COLLECTE";
            default -> r.etat().name();
        };
        return issue(r, statut, null, e);
    }

    private static Integer numeroDeReponse(Session s, EntityExtractor.Reponse reponse) {
        if (reponse == null) return null;
        for (int i = 0; i < s.options.size(); i++) if (reponse.equals(s.options.get(i).valeur())) return i + 1;
        return null;
    }

    private static Issue issue(Reponse r, String statut, Double confiance, Entites e) {
        return new Issue(r, statut, confiance, e, r.intention());
    }
}
