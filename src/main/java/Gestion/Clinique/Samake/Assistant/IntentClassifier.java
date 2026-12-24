package Gestion.Clinique.Samake.Assistant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Reconnaissance d'intention sans modèle de langue : plus proche exemple + centroïde par intention
 * (similarité cosinus sur {@link EncodeurTexte}), complétés par des règles déterministes sur les mots-clés.
 * Sous le seuil de confiance, ou quand deux intentions sont trop proches, rien n'est exécuté :
 * l'appelant propose des choix ({@link Classification#ambigu()} / {@link Intention#UNKNOWN}).
 *
 * <p>Empreinte : environ 120 exemples encodés, quelques centaines de Ko ; classification en O(n exemples).</p>
 */
@Component
public class IntentClassifier {

    /** Exemples d'apprentissage : phrases réelles, formulations familières et fautes fréquentes comprises. */
    static final Map<Intention, List<String>> EXEMPLES = carte(
        Intention.CREATE_CONSULTATION, List.of(
            "créer une consultation", "créer un ticket de consultation", "nouvelle consultation pour un patient",
            "enregistrer un patient pour une consultation", "ouvrir un ticket pour le patient", "faire un ticket",
            "je veux faire consulter un patient", "ajoute une consultation pour Awa Diarra", "nouveau ticket",
            "inscrire le patient pour voir le médecin", "le patient vient pour une consultation", "faire passer le patient chez le médecin",
            "un patient est arrivé il faut l'enregistrer", "créer consultation pour demain", "prendre en charge un nouveau patient à l'accueil",
            "faire une fiche de consultation", "nouvelle visite", "enregistre une visite médicale", "consultation pédiatrique pour l'enfant",
            "cree un ticket", "nouvele consultaion", "ticket pour consultation générale", "envoyer le patient en consultation", "le malade veut voir le médecin", "le patient veut voir le docteur",
            "il faut un ticket pour l'enfant", "envoie le patient chez le docteur", "fais passer le malade", "un tiket pour",
            "ticket de consulation", "fait passer la patiente en consultation"),
        Intention.CREATE_PATIENT, List.of(
            "enregistrer un nouveau patient", "nouveau patient", "créer un patient", "ajouter un patient", "inscrire un nouveau patient",
            "créer le dossier d'un patient", "ouvrir un dossier patient", "nouvelle fiche patient", "le patient n'est pas encore enregistré",
            "il n'est pas enregistré", "enregistre Adama Samaké", "ajoute la patiente Fatoumata Keita", "créer une fiche pour un nouveau malade",
            "inscription d'un patient", "nouveau malade", "nouvel patient", "nouvo patient", "il faut d'abord l'enregistrer",
            "créer un dossier médical", "inscrire la patiente", "inscris le malade"),
        Intention.CREATE_MOTIF, List.of(
            "créer un motif de consultation", "ajouter un motif de consultation", "nouveau motif", "créer un tarif de consultation",
            "définir le prix de la consultation", "ajouter un tarif", "créer le motif consultation prénatale à 4000",
            "on a besoin d'un motif de consultation", "mettre un prix pour la consultation", "les tarifs des consultations",
            "nouveau type de consultation avec son prix", "creer une motif", "ajoute le motif consultation générale 5000 francs",
            "fixer le tarif", "motif de consultation"),
        Intention.CREATE_DEPENSE, List.of(
            "créer une dépense", "je veux créer une dépense", "saisir une dépense", "enregistrer une dépense", "nouvelle dépense",
            "ajoute une dépense de 25000 pour le gasoil", "noter une dépense", "on a acheté du carburant", "j'ai payé l'électricité",
            "enregistre l'achat de gants", "dépense de 50 000 F pour la réparation du climatiseur", "faire une dépense",
            "on a payé le gardien", "sortie d'argent pour le loyer", "achat de fournitures de bureau", "nouvelle depence",
            "cree une depense", "je dois enregistrer une facture du fournisseur", "les salaires du mois à enregistrer",
            "j'ai payé la facture EDM", "on a payé le plombier", "enregistre le salaire du gardien", "sortie d'argent pour le gardien", "payé la facture d'eau",
            "on a donné l'argent au mécanicien", "facture de la Somagep payée", "frais de transport payés"),
        Intention.CREATE_STAFF, List.of(
            "créer un compte pour un caissier", "crée moi un compte d'un caissier", "ajoute un nouveau membre du personnel",
            "créer un utilisateur", "enregistre la nouvelle infirmière", "ajouter un médecin à la clinique", "nouveau compte utilisateur",
            "crée le compte de la sage-femme Awa Traoré", "inscrire un employé", "donner un compte au nouveau laborantin",
            "crée un accès pour le comptable", "on a recruté une caissière", "ajouter un agent", "créer un compte du personnel avec un rôle",
            "il faut un compte pour le nouveau pharmacien", "fais un compte à la réceptionniste", "crée un compte administrateur",
            "aide moi à créer un personnel", "assiste moi pour créer un compte du personnel", "enregistre la secrétaire", "enregistre le nouveau gardien comme utilisateur", "aide moi à ajouter un employé avec son rôle"),
        Intention.REPORT_FEEDBACK, List.of(
            "signaler un problème", "j'ai un problème avec l'application", "la caisse ne marche pas", "l'application est très lente",
            "je veux proposer une amélioration", "j'ai une idée pour améliorer le logiciel", "il y a un bug", "envoyer une suggestion à Keneyaso",
            "l'impression du reçu ne fonctionne pas", "le logiciel plante quand j'enregistre", "faire une réclamation", "faire une remarque sur l'application",
            "ça bloque quand je valide", "message d'erreur sur la page du laboratoire", "dire à Keneyaso ce qui ne va pas",
            "ce serait bien d'avoir un rapport mensuel", "signale que le bouton enregistrer ne répond pas",
            "l'imprimante n'imprime plus les reçus", "ça ne marche plus depuis ce matin", "la page ne s'affiche plus"),
        Intention.DECIDE_DEPENSE, List.of(
            "valider une dépense", "valide la dépense DEP-2026-00003", "approuver la dépense", "rejeter la dépense",
            "refuse cette dépense", "payer la dépense", "paye la dépense DEP-2026-00004 en espèces", "décaisser une dépense",
            "valider les dépenses en attente", "les dépenses à valider", "régler une dépense validée", "je veux payer une dépense",
            "il faut valider la dépense du gasoil"),
        Intention.HELP, List.of(
            "comment faire", "où trouver", "comment saisir une dépense", "où est la caisse", "comment imprimer un reçu",
            "comment ajouter un médicament au stock", "où voir les résultats d'analyse", "comment créer un compte pour le personnel",
            "comment hospitaliser un patient", "à quoi sert ce menu", "explique-moi le laboratoire", "aide",
            "je ne trouve pas la page", "comment donner des droits à un utilisateur", "comment prendre un rendez-vous",
            "comment enregistrer un accouchement", "montre-moi où faire", "c'est où", "comment ça marche"),
        Intention.CHECK_STATUS, List.of(
            "où en est le ticket 12", "statut du ticket", "état de la dépense DEP-2026-00003", "suivre une dépense",
            "le ticket est-il payé", "est-ce que la dépense a été validée", "où en est ma demande de dépense",
            "vérifier le statut", "suivi du ticket numéro 5", "mon abonnement est-il actif", "jusqu'à quand va l'abonnement",
            "la dépense est payée ou pas", "avancement du dossier", "quel est l'état du ticket", "voir le statut de la facture",
            "ma dépense est où", "le patient a déjà payé son ticket", "date de fin de l'abonnement", "statut", "etat du ticket 3",
            "qui doit encore à la caisse", "impayé de Awa Diarra", "combien doit Moussa Traoré", "les impayés du jour",
            "retrouver un impayé", "reste à payer pour la patiente", "est-ce que Fatoumata a payé", "patients pas encore payés",
            "résultat du labo de Moussa", "où en est l'analyse de Awa", "suivre une demande au laboratoire", "les examens de Kadiatou sont prêts",
            "résultats de la NFS de Bakary", "le prélèvement de la patiente est fait"),
        Intention.CLINIC_AUDIT, List.of(
            "faire l'audit de la clinique", "audit de la structure", "évaluer la conformité du centre", "auditer le centre de santé",
            "diagnostic de la clinique", "est-ce que ma clinique est conforme", "contrôle qualité de la structure",
            "inspection de la clinique", "évaluation de la structure", "vérifier si on respecte les normes",
            "lancer un audit", "points faibles de la clinique", "audit qualité hygiène", "notre centre est-il aux normes",
            "faire le bilan de conformité", "audite la clinique", "contrôler l'organisation du centre"),
        Intention.PROMOTER_GUIDE, List.of(
            "guide du promoteur", "par où commencer", "quelles sont les prochaines étapes", "comment démarrer ma clinique",
            "j'ouvre une clinique que dois-je faire", "aide-moi à lancer la structure", "étapes pour mettre en place le centre",
            "que me reste-t-il à configurer", "comment bien paramétrer la structure", "conseils pour le promoteur",
            "je suis promoteur guide moi", "mise en route du centre de santé", "checklist de démarrage",
            "qu'est-ce qui manque pour bien démarrer", "accompagnement pour ouvrir un cabinet", "prochaine étape"));

    /** Ordre de décider (« valide… », « je veux payer… ») : ce n'est pas une question de suivi. */
    static final String DECISION = "(^|\\b(je veux|je voudrais|il faut|peux tu|tu peux|veuillez|on doit|je vais|merci de)\\s)"
        + "(valide\\w*|rejet\\w*|refuse\\w*|pay(?!ement)\\w*|paie(?!ment)\\w*|regle\\w*|approuv\\w*|decaiss\\w*)\\b";

    private static final Map<Intention, List<Pattern>> REGLES = carte(
        Intention.CREATE_CONSULTATION, List.of(
            Pattern.compile("\\b(cre|creer|cree|ouvr\\w*|nouve\\w*|nouvo|enregistr\\w*|ajout\\w*|fai\\w*|inscri\\w*)\\b.*\\b(consult\\w*|ticket|visite)"),
            Pattern.compile("\\bkycreer\\b.*\\bkyticket\\b(?!.*\\bky(personnel|depense)\\b)|\\b(tic?k+e?t\\w*|consul\\w*) (\\w+ )?(pour|de) [a-z]"),
            Pattern.compile("\\b(consul\\w*|visite|voir (le |la |un |une )?(docteur|medecin|sage femme|infirmi\\w*|kine\\w*|specialiste|pediatre|gyneco\\w*)|tic?k+e?t\\w*|tiquet\\w*)\\b"
                + "|\\b(envoi\\w*|fai\\w* passer|passe\\w*)\\b.*\\b(chez (le |la )?(docteur|medecin|sage femme)|en consult\\w*)\\b"
                + "|\\bfai\\w* passer (le |la |l )?(malade|patient\\w*)\\b")),
        Intention.CHECK_STATUS, List.of(
            Pattern.compile("\\b(statut|etat|ou en (est|sont)|suivi|suivre|avancement|deja paye|a ete (valide|paye)\\w*)\\b"),
            Pattern.compile("\\b(dep \\d{4} \\d{1,6}|ticket (n |no |numero )?\\d{1,9})\\b"),
            Pattern.compile("\\babonnement\\b"),
            Pattern.compile(ParcoursStatut.IMPAYE.pattern()),
            Pattern.compile("^(?!.*\\b(imprim\\w*|donn\\w*|remet\\w*|comment|ecran|saisi\\w*|valid\\w*|cre\\w*|ajout\\w*|prescri\\w*|configur\\w*|references?)\\b)"
                + "(?:.*\\b(resultats?|analyses?|examens?|prelevements?|nfs|glycemie|goutte epaisse)\\b.*\\b(de|du|pour) [a-z]"
                + "|.*\\blabo\\w*\\b.*\\b(de|pour) [a-z]{3,}|.*\\bsuivre (une |la )?demande\\b"
                + "|.*\\b(prets?|pretes?|sorti\\w*|fait)\\b.*\\b(resultats?|analyses?|examens?|prelevements?)\\b"
                + "|.*\\b(resultats?|analyses?|examens?|prelevements?)\\b.*\\b(prets?|pretes?|sorti\\w*|fait)\\b)")),
        Intention.CREATE_PATIENT, List.of(
            Pattern.compile("\\b(nouve\\w*|nouvo|enregistr\\w*|inscri\\w*|ajout\\w*|cre\\w*|ouvr\\w*)\\b.*\\b(patiente?s?|malades?|dossiers? (patient|medical)|fiche patient)\\b"
                + "|\\b(cre\\w*|ouvr\\w*)( le| la| un| une)? (dossier|fiche) (de|d|du|pour)\\b"
                + "|\\bkycreer\\b.*\\bkypatient\\b(?!.*\\bky(ticket|personnel|depense|argent)\\b)"),
            Pattern.compile("\\b(pas (encore )?(enregistr|inscri)\\w*|nouveau patient|nouvelle patiente|nouveau malade)\\b"
                + "|\\b(enregistr\\w*|inscri\\w*|ajout\\w*|cre\\w*)( le| la| un| une| nouveau| nouvelle| nouvel)* (patiente?|malade)\\b")),
        Intention.CREATE_MOTIF, List.of(
            Pattern.compile("\\bmotifs?\\b"),
            Pattern.compile("\\b(tarifs?|prix (de la |des |du )?(consult\\w*|motif\\w*)|type de consultation)\\b")),
        Intention.HELP, List.of(
            Pattern.compile("^(comment|aide|a quoi|c est quoi|explique\\w*|montre\\w*)\\b|\\b(comment (on |je |faire|ajout|cre|sais|enregistr|imprim|donn|voir|trouv)\\w*|ou (se )?trouv\\w*|ou (est|sont)|c est ou|a quoi sert|je ne trouve pas|je trouve pas)\\b")),
        Intention.CREATE_DEPENSE, List.of(
            Pattern.compile("\\b(cre\\w*|ajout\\w*|nouvel\\w*|enregistr\\w*|saisi\\w*|not\\w*|fai\\w*|nouvo)\\b.*\\bdepen[cs]\\w*"),
            Pattern.compile("\\bdepen[cs]\\w* (de \\d|pour)|\\b(achat|achete\\w*|j ai paye|on a paye|ai regle|a regle|sortie d argent)\\b"
                + "|\\b(enregistr\\w*|not\\w*|saisi\\w*)\\b.*\\b(salaires?|loyer|facture|carburant|gasoil|achat)\\b|\\bfacture\\b.*\\bpayee?s?\\b"
                + "|\\bkyargent kyargent\\b(?!.*\\bky(ticket|personnel)\\b)")),
        Intention.DECIDE_DEPENSE, List.of(
            Pattern.compile(DECISION),
            Pattern.compile("\\b(valid\\w*|rejet\\w*|refus\\w*|pay(?!ement)\\w*|paie(?!ment)\\w*|regl\\w*|approuv\\w*|decaiss\\w*)\\b.*\\bdepen[cs]\\w*|\\bdepen[cs]\\w* a (valider|payer)\\b"
                + "|\\bkydepense\\b.*\\bkymode\\b")),
        Intention.CREATE_STAFF, List.of(
            Pattern.compile("\\b(cre\\w*|ajout\\w*|nouvel\\w*|nouveau|enregistr\\w*|inscri\\w*|ouvr\\w*|recrut\\w*)\\b.*\\b(comptes?|utilisateur\\w*|personnel|employe\\w*|agent|caissier\\w*|infirmi\\w*|medecin\\w*|docteur|sage femme|laborantin\\w*|pharmacien\\w*|comptable|receptionniste|secretaire|kine\\w*|aide soignant\\w*|collaborat\\w*|administrat\\w*|technicien\\w*|gerant\\w*|gardien\\w*|chauffeur\\w*|vigile\\w*|manoeuvre\\w*)\\b"),
            Pattern.compile("\\b(compte|acces) (d un |d une |du |de la |de l |pour (le |la |l |un |une )?|au |a la )?(nouve\\w* )?(comptes?|utilisateur\\w*|personnel|employe\\w*|agent|caissier\\w*|infirmi\\w*|medecin\\w*|docteur|sage femme|laborantin\\w*|pharmacien\\w*|comptable|receptionniste|secretaire|kine\\w*|aide soignant\\w*|collaborat\\w*|administrat\\w*|technicien\\w*|gerant\\w*|gardien\\w*|chauffeur\\w*|vigile\\w*|manoeuvre\\w*)\\b")),
        Intention.REPORT_FEEDBACK, List.of(
            Pattern.compile("\\b(signal\\w*|bug\\w*|beug\\w*|plant\\w*|(ne|n) (marche|fonctionne|repond|s affiche|s ouvre|imprime|charge) (pas|plus|rien)|marche (pas|plus)|fonctionne (pas|plus)|depuis ce matin"
                + "|repond pas|bloqu\\w*|tres lent\\w*|trop lent\\w*|est lent\\w*|message d erreur|erreur \\d{3}|panne|reclamation\\w*|suggestion\\w*|amelior\\w*)\\b"),
            Pattern.compile("\\b(probleme|souci|idee|remarque|ce serait bien|il faudrait (ajouter|que l application)|propos\\w* (une|des|d))\\b"
                + ".*\\b(application|logiciel|keneyaso|systeme|page|ecran|bouton|module|caisse|labo\\w*|impression|ameliorer|fonction\\w*)\\b"
                + "|^(j ai|on a|nous avons) (un |une |des )?(probleme|souci|idee|suggestion)")),
        Intention.CLINIC_AUDIT, List.of(Pattern.compile("\\b(audit\\w*|conform\\w*|inspection|evalu\\w*|aux normes|diagnostic)\\b")),
        Intention.PROMOTER_GUIDE, List.of(
            Pattern.compile("\\b(commenc\\w*|manqu\\w*|configur\\w*|parametr\\w*|mettre en place)\\b"),
            Pattern.compile("\\b(promoteur|guide\\w*|par ou commencer|demarr\\w*|prochaines? etapes?|checklist|mise en route|lancer (la|ma|le) (structure|clinique|centre|cabinet))\\b")));
    /** Règles qui écartent une intention voisine : « créer un motif de consultation » n'est pas « créer une consultation ». */
    private static final Map<Intention, Pattern> CONTRE_REGLES = Map.of(
        Intention.CREATE_CONSULTATION, Pattern.compile("^combien (de|d|y a)\\b|\\b(motifs?|tarifs?)\\b(?!.*\\bpour [a-z])|\\btypes? de consul\\w*|\\b(comptes?|utilisateurs?|personnel|employe\\w*)\\b"),
        Intention.CREATE_PATIENT, Pattern.compile("\\b(ticket|consult\\w*|motifs?|tarifs?|personnel|utilisateurs?|employe\\w*|caissier\\w*|infirmi\\w*|laborantin\\w*|comptable|receptionniste|pharmacien\\w*|sage femme)\\b"),
        Intention.CREATE_STAFF, Pattern.compile("\\b(patiente?s?|malades?|ticket|argent|salaires?|avance sur salaire|sortie d argent)\\b"),
        Intention.CHECK_STATUS, Pattern.compile("\\b(motifs?|tarifs?)\\b|" + DECISION
            + "|\\b(cre\\w*|ajout\\w*|nouvel\\w*|enregistr\\w*|saisi\\w*)\\b.*\\bdepen[cs]"),
        Intention.CREATE_DEPENSE, Pattern.compile(DECISION + "|\\b(valid\\w*|rejet\\w*) (la |cette |les )?depen|\\b(motifs?|tarifs?)\\b"));
    private static final double BONUS_REGLE = 0.22, BONUS_MAX = 0.35, MALUS = 0.30;

    private final EncodeurTexte encodeur;
    private final double seuil;
    private final double marge;
    private final Map<Intention, List<Map<Integer, Float>>> vecteurs = new EnumMap<>(Intention.class);
    private final Map<Intention, Map<Integer, Float>> centroides = new EnumMap<>(Intention.class);

    public IntentClassifier(Optional<EncodeurTexte> encodeur,
                            @Value("${keneyaso.assistant.seuil-confiance:${KENEYASO_ASSISTANT_SEUIL:0.40}}") double seuil,
                            @Value("${keneyaso.assistant.marge-ambiguite:${KENEYASO_ASSISTANT_MARGE:0.06}}") double marge) {
        this.encodeur = encodeur.orElseGet(EncodeurHache::new);
        if (seuil <= 0 || seuil >= 1 || marge < 0 || marge >= 0.5) throw new IllegalArgumentException("Seuils de l'assistant invalides");
        this.seuil = seuil;
        this.marge = marge;
        List<String> corpus = EXEMPLES.values().stream().flatMap(List::stream).map(Concepts::enrichir).toList();
        this.encodeur.apprendre(corpus);
        EXEMPLES.forEach((intention, phrases) -> {
            List<Map<Integer, Float>> liste = phrases.stream().map(Concepts::enrichir).map(this.encodeur::encoder).toList();
            vecteurs.put(intention, liste);
            centroides.put(intention, centroide(liste));
        });
    }

    public record Score(Intention intention, double confiance) {}

    public record Classification(Intention intention, double confiance, double seuil, boolean ambigu, List<Score> alternatives) {}

    public Classification classifier(String texte) {
        // Texte enrichi de ses concepts (kycreer, kypatient…) : sert à la ressemblance comme aux règles.
        String plat = Concepts.enrichir(texte);
        Map<Integer, Float> v = encoder(plat);
        List<Score> scores = new ArrayList<>();
        for (Intention intention : vecteurs.keySet()) {
            double proche = vecteurs.get(intention).stream().mapToDouble(e -> EncodeurTexte.cosinus(v, e)).max().orElse(0);
            double centre = EncodeurTexte.cosinus(v, centroides.get(intention));
            double bonus = Math.min(BONUS_MAX, REGLES.getOrDefault(intention, List.of()).stream()
                .filter(p -> p.matcher(plat).find()).count() * BONUS_REGLE);
            Pattern contre = CONTRE_REGLES.get(intention);
            double malus = contre != null && contre.matcher(plat).find() ? MALUS : 0;
            scores.add(new Score(intention, arrondi(Math.max(0, Math.min(1, 0.65 * proche + 0.35 * centre + bonus - malus)))));
        }
        scores.sort(Comparator.comparingDouble(Score::confiance).reversed());
        Score premier = scores.get(0), second = scores.get(1);
        if (premier.confiance() < seuil)
            return new Classification(Intention.UNKNOWN, premier.confiance(), seuil, false, scores.subList(0, 3));
        boolean ambigu = premier.confiance() - second.confiance() < marge && second.confiance() >= seuil;
        return new Classification(premier.intention(), premier.confiance(), seuil, ambigu, scores.subList(0, 3));
    }

    public double seuil() { return seuil; }

    /** Table intention → valeur, sans la limite de dix entrées de Map.of. */
    @SuppressWarnings("unchecked")
    private static <V> Map<Intention, V> carte(Object... cleValeur) {
        Map<Intention, V> m = new EnumMap<>(Intention.class);
        for (int i = 0; i < cleValeur.length; i += 2) m.put((Intention) cleValeur[i], (V) cleValeur[i + 1]);
        return Collections.unmodifiableMap(m);
    }

    private Map<Integer, Float> encoder(String enrichi) { return encodeur.encoder(enrichi); }

    private static Map<Integer, Float> centroide(List<Map<Integer, Float>> liste) {
        Map<Integer, Float> somme = new HashMap<>();
        liste.forEach(v -> v.forEach((k, x) -> somme.merge(k, x, Float::sum)));
        double norme = Math.sqrt(somme.values().stream().mapToDouble(x -> x * x).sum());
        if (norme > 0) somme.replaceAll((k, x) -> (float) (x / norme));
        return somme;
    }

    private static double arrondi(double x) { return Math.round(x * 1000) / 1000.0; }
}
