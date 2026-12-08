package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.Accouchement.Liquide;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Presentation;
import Gestion.Clinique.Samake.Maternite.Grossesse.Risque;
import Gestion.Clinique.Samake.Maternite.MaterniteService.Alerte;
import Gestion.Clinique.Samake.Maternite.MaterniteService.Classe;
import Gestion.Clinique.Samake.Maternite.MaterniteService.Controle;
import Gestion.Clinique.Samake.Maternite.MaterniteService.Niveau;
import Gestion.Clinique.Samake.Maternite.SuiviTravail.LiquideTravail;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

import static Gestion.Clinique.Samake.Maternite.AlertesMaternite.SEMAINE;

/**
 * Repères du guide de gestion du travail d'accouchement (GGTA, OMS 2020) : classement Normal / Alerte / Référence de l'admission,
 * seuils d'alerte de chaque colonne du partographe, durée maximale à chaque dilatation et rythme des contrôles.
 */
final class AlertesTravail {
    /** Durée maximale (minutes) passée à une dilatation donnée (index = cm) avant une alerte de non-progression. */
    static final int[] LIMITE_DILATATION = {0, 0, 0, 0, 0, 360, 300, 180, 150, 120, 0};
    /** Contrôle attendu toutes les 30 minutes en phase active, toutes les 15 minutes au deuxième stade. */
    static final int CONTROLE_ACTIF = 30;
    static final int CONTROLE_DEUXIEME = 15;
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Africa/Bamako"));

    private AlertesTravail() { }

    // ------------------------------------------------------------ Admission

    static List<Controle> admission(AdmissionTravail a, Grossesse g, int nombreCpn, int age) {
        List<Controle> c = new ArrayList<>();
        Integer taille = g.getTailleMere();
        c.add(taille == null ? nr("RISQUE", "Taille") : taille < 150
                ? new Controle("RISQUE", "Taille", taille + " cm", Classe.REFERENCE, "Taille < 150 cm : risque de disproportion, accouchement en milieu chirurgical.")
                : ok("RISQUE", "Taille", taille + " cm"));
        c.add(a.getHemorragie() == null ? nr("RISQUE", "Hémorragie") : a.getHemorragie()
                ? new Controle("RISQUE", "Hémorragie", "Oui", Classe.REFERENCE, "Saignement : deux voies veineuses, groupe sanguin, référer ou évacuer.")
                : ok("RISQUE", "Hémorragie", "Non"));
        String terme = AlertesMaternite.sa(age);
        if (age < 28 * SEMAINE) c.add(new Controle("RISQUE", "À terme", terme, Classe.REFERENCE, "Grande prématurité : référer vers une néonatologie."));
        else if (age < 37 * SEMAINE) c.add(new Controle("RISQUE", "À terme", terme, Classe.ALERTE,
                age < 34 * SEMAINE ? "Prématurité : corticoïdes anténatals, préparer la réanimation du nouveau-né." : "Prématurité : préparer la réanimation du nouveau-né."));
        else if (age >= 42 * SEMAINE) c.add(new Controle("RISQUE", "À terme", terme, Classe.ALERTE, "Terme dépassé : surveiller le rythme cardiaque fœtal de près."));
        else c.add(ok("RISQUE", "À terme", terme));
        c.add(nombreCpn == 0 ? new Controle("RISQUE", "CPN", "Aucune", Classe.ALERTE, "Aucune CPN : faire le test VIH, la syphilis, l’hémoglobine et le groupe sanguin en urgence.")
                : ok("RISQUE", "CPN", nombreCpn + " CPN"));
        Set<Risque> risques = g.risques();
        c.add(risques.isEmpty() ? ok("RISQUE", "Grossesse à risque", "Non")
                : new Controle("RISQUE", "Grossesse à risque", risques.stream().map(r -> r.libelle).collect(Collectors.joining(", ")), Classe.REFERENCE,
                "Grossesse à risque : prise en charge par un médecin ou référence."));
        c.add(g.getCesariennes() > 0
                ? new Controle("RISQUE", "Césarienne antérieure", g.getCesariennes() + " césarienne(s)", Classe.REFERENCE, "Utérus cicatriciel : accoucher en milieu chirurgical.")
                : ok("RISQUE", "Césarienne antérieure", "Non"));
        c.add(presentation(a.getPresentation()));
        if (g.getParite() == 0) c.add(ok("RISQUE", "Dernier enfant", "Primipare"));
        else c.add(a.getDernierEnfantMortNe() == null ? nr("RISQUE", "Dernier enfant") : a.getDernierEnfantMortNe()
                ? new Controle("RISQUE", "Dernier enfant", "Mort-né", Classe.ALERTE, "Antécédent de mort-né : surveillance rapprochée du rythme cardiaque fœtal.")
                : ok("RISQUE", "Dernier enfant", "Vivant"));

        Integer sys = a.getTensionSystolique();
        Integer dia = a.getTensionDiastolique();
        if (sys == null) c.add(nr("EXAMEN", "TA"));
        else if (sys > 160 || dia > 100) c.add(new Controle("EXAMEN", "TA", sys + "/" + dia, Classe.REFERENCE, "TA > 16/10 : sulfate de magnésium, antihypertenseur, référer."));
        else if (sys >= 140 || dia >= 90) c.add(new Controle("EXAMEN", "TA", sys + "/" + dia, Classe.ALERTE, "TA ≥ 14/9 : protéinurie, recontrôler toutes les 30 minutes."));
        else c.add(ok("EXAMEN", "TA", sys + "/" + dia));
        Integer pouls = a.getPouls();
        if (pouls == null) c.add(nr("EXAMEN", "Pouls"));
        else if (pouls >= 120) c.add(new Controle("EXAMEN", "Pouls", pouls + "/min", Classe.REFERENCE, "Pouls ≥ 120 : rechercher une hémorragie, une infection, référer."));
        else if (pouls > 100 || pouls < 60) c.add(new Controle("EXAMEN", "Pouls", pouls + "/min", Classe.ALERTE, "Pouls anormal : recontrôler, rechercher saignement ou fièvre."));
        else c.add(ok("EXAMEN", "Pouls", pouls + "/min"));
        Double t = a.getTemperature();
        if (t == null) c.add(nr("EXAMEN", "Température"));
        else if (t > 38) c.add(new Controle("EXAMEN", "Température", t + " °C", Classe.REFERENCE, "Fièvre > 38 °C : antibiotiques, rechercher une chorioamniotite, référer."));
        else if (t >= 37.5) c.add(new Controle("EXAMEN", "Température", t + " °C", Classe.ALERTE, "Température ≥ 37,5 °C : recontrôler, faire boire, rechercher le paludisme."));
        else c.add(ok("EXAMEN", "Température", t + " °C"));
        Double hu = a.getHauteurUterine();
        if (hu == null) c.add(nr("EXAMEN", "Hauteur utérine"));
        else if (hu > 36) c.add(new Controle("EXAMEN", "Hauteur utérine", hu + " cm", Classe.REFERENCE, "HU > 36 cm : macrosomie, grossesse multiple ou hydramnios, référer."));
        else if (hu >= 36) c.add(new Controle("EXAMEN", "Hauteur utérine", hu + " cm", Classe.ALERTE, "HU à 36 cm : surveiller la descente et la progression."));
        else c.add(ok("EXAMEN", "Hauteur utérine", hu + " cm"));
        Integer bcf = a.getBruitsCoeur();
        if (bcf == null) c.add(nr("EXAMEN", "BCF"));
        else if (bcf < 100 || bcf > 180) c.add(new Controle("EXAMEN", "BCF", bcf + "/min", Classe.REFERENCE, "Souffrance fœtale : décubitus latéral gauche, oxygène, extraction rapide ou référence."));
        else if (bcf < 120 || bcf > 160) c.add(new Controle("EXAMEN", "BCF", bcf + "/min", Classe.ALERTE, "BCF anormal : réécouter pendant et après une contraction."));
        else c.add(ok("EXAMEN", "BCF", bcf + "/min"));
        Integer cu = a.getContractions();
        if (cu == null) c.add(nr("EXAMEN", "Contractions"));
        else if (cu > 5) c.add(new Controle("EXAMEN", "Contractions", cu + "/10 min", Classe.REFERENCE, "Plus de 5 contractions en 10 minutes : arrêter l’ocytocine, rechercher une rupture utérine."));
        else if (cu <= 2) c.add(new Controle("EXAMEN", "Contractions", cu + "/10 min", Classe.ALERTE, "Contractions insuffisantes : réévaluer, faux travail ou dystocie dynamique."));
        else c.add(ok("EXAMEN", "Contractions", cu + "/10 min"));
        c.add(poche(a));
        return c;
    }

    private static Controle presentation(Presentation p) {
        if (p == null) return nr("RISQUE", "Présentation");
        String v = p.libelle;
        if (p == Presentation.CEPHALIQUE || p == Presentation.CEPHALIQUE_SOMMET) return ok("RISQUE", "Présentation", v);
        if (p == Presentation.CEPHALIQUE_FRONT || p == Presentation.CEPHALIQUE_BREGMA || p == Presentation.TRANSVERSE) {
            return new Controle("RISQUE", "Présentation", v, Classe.REFERENCE, "Présentation dystocique : césarienne, référer.");
        }
        return new Controle("RISQUE", "Présentation", v, Classe.ALERTE, p.siege() ? "Siège : accoucheur expérimenté, préparer la réanimation." : "Présentation à surveiller : accoucheur expérimenté.");
    }

    private static Controle poche(AdmissionTravail a) {
        Instant rupture = a.getRuptureMembranes();
        if (rupture != null && Duration.between(rupture, a.getAdmiseLe()).toHours() >= 12) {
            return new Controle("EXAMEN", "Poche des eaux", "Rompue depuis " + Duration.between(rupture, a.getAdmiseLe()).toHours() + " h", Classe.REFERENCE,
                    "Rupture ≥ 12 h : antibiotiques, surveiller la température.");
        }
        Liquide l = a.getLiquide();
        if (l == Liquide.MECONIAL || l == Liquide.SANGLANT || l == Liquide.PURULENT) {
            return new Controle("EXAMEN", "Poche des eaux", "Liquide " + l.name().toLowerCase(Locale.ROOT), Classe.ALERTE, "Liquide teinté : surveiller le rythme cardiaque fœtal, préparer la réanimation.");
        }
        if (rupture == null && l == null) return nr("EXAMEN", "Poche des eaux");
        return ok("EXAMEN", "Poche des eaux", rupture == null ? "Intacte" : "Rompue, liquide clair");
    }

    // ------------------------------------------------------------ Partographe

    /** Valeurs d'alerte d'une colonne du partographe (colonne « ALERTE » du guide), plus la non-progression de la dilatation. */
    static List<String> colonne(SuiviTravail s, List<SuiviTravail> tous, int parite) {
        List<String> a = new ArrayList<>();
        if (Boolean.FALSE.equals(s.getAccompagnant())) a.add("Pas d’accompagnant");
        if (Boolean.FALSE.equals(s.getAntiDouleur())) a.add("Pas de soulagement de la douleur");
        if (Boolean.FALSE.equals(s.getLiquidesOraux())) a.add("Pas de liquides par voie orale");
        if (s.getPosture() == SuiviTravail.Posture.DECUBITUS_DORSAL) a.add("Décubitus dorsal");
        Integer rcf = s.getRcfBase();
        if (rcf != null && (rcf < 120 || rcf >= 160)) a.add("RCF de base " + rcf + "/min");
        if (s.getRalentissement() == SuiviTravail.Ralentissement.TARDIF) a.add("Ralentissements tardifs du RCF");
        if (s.getLiquide() == LiquideTravail.MECONIAL_3) a.add("Liquide méconial épais (M+++)");
        if (s.getLiquide() == LiquideTravail.SANGLANT) a.add("Liquide sanglant");
        if (s.getPosition() == SuiviTravail.Position.POSTERIEURE) a.add("Position postérieure");
        if (s.getPosition() == SuiviTravail.Position.TRANSVERSE) a.add("Position transverse");
        if (s.getBosse() != null && s.getBosse() >= 3) a.add("Bosse séro-sanguine +++");
        if (s.getModelage() != null && s.getModelage() >= 3) a.add("Modelage de la tête +++");
        Integer pouls = s.getPouls();
        if (pouls != null && (pouls < 60 || pouls >= 120)) a.add("Pouls " + pouls + "/min");
        Integer sys = s.getTensionSystolique();
        if (sys != null && (sys < 80 || sys >= 140)) a.add("TA systolique " + sys);
        if (s.getTensionDiastolique() != null && s.getTensionDiastolique() >= 90) a.add("TA diastolique " + s.getTensionDiastolique());
        Double t = s.getTemperature();
        if (t != null && (t < 35 || t >= 37.5)) a.add("Température " + t + " °C");
        if (s.getProteinurie() != null && s.getProteinurie() >= 2) a.add("Protéinurie ++");
        if (s.getAcetonurie() != null && s.getAcetonurie() >= 2) a.add("Acétonurie ++");
        Integer cu = s.getContractions();
        if (cu != null && (cu <= 2 || cu > 5)) a.add(cu + " contraction(s) en 10 min");
        Integer duree = s.getDureeContractions();
        if (duree != null && (duree < 20 || duree > 60)) a.add("Contractions de " + duree + " s");
        String stagnation = stagnation(s, tous, s.getFaiteLe());
        if (stagnation != null) a.add(stagnation);
        String deuxieme = deuxiemeStade(tous, s.getFaiteLe(), parite);
        if (deuxieme != null && s.isDeuxiemeStade()) a.add(deuxieme);
        return a;
    }

    /** Pas de progrès : temps passé à la dilatation actuelle depuis qu'elle a été atteinte, au-delà de la limite du guide. */
    static String stagnation(SuiviTravail s, List<SuiviTravail> tous, Instant a) {
        Integer d = s.getDilatation();
        if (d == null || d < 5 || d > 9) return null;
        Instant atteinte = null;
        for (SuiviTravail x : tous) {
            if (x.getFaiteLe().isAfter(s.getFaiteLe())) break;
            if (x.getDilatation() == null) continue;
            if (x.getDilatation() >= d) { if (atteinte == null) atteinte = x.getFaiteLe(); }
            else atteinte = null;
        }
        if (atteinte == null) return null;
        long minutes = Duration.between(atteinte, a).toMinutes();
        if (minutes < LIMITE_DILATATION[d]) return null;
        return "Pas de progrès à " + d + " cm depuis " + duree(minutes) + " (limite " + duree(LIMITE_DILATATION[d]) + ")";
    }

    /** Deuxième stade trop long : 3 h chez la primipare, 2 h chez la multipare. */
    static String deuxiemeStade(List<SuiviTravail> tous, Instant a, int parite) {
        Instant debut = tous.stream().filter(SuiviTravail::isDeuxiemeStade).map(SuiviTravail::getFaiteLe).findFirst().orElse(null);
        if (debut == null || a.isBefore(debut)) return null;
        long minutes = Duration.between(debut, a).toMinutes();
        int limite = parite == 0 ? 180 : 120;
        return minutes >= limite ? "Deuxième stade depuis " + duree(minutes) + " (limite " + duree(limite) + ")" : null;
    }

    /** Heure du prochain contrôle attendu. */
    static Instant prochainControle(AdmissionTravail a, List<SuiviTravail> suivis) {
        SuiviTravail dernier = suivis.isEmpty() ? null : suivis.get(suivis.size() - 1);
        Instant depuis = dernier == null ? a.getAdmiseLe() : dernier.getFaiteLe();
        return depuis.plus(Duration.ofMinutes(dernier != null && dernier.isDeuxiemeStade() ? CONTROLE_DEUXIEME : CONTROLE_ACTIF));
    }

    /** Points d'attention du travail en cours, ajoutés aux alertes de la grossesse tant que l'accouchement n'est pas enregistré. */
    static List<Alerte> enCours(Grossesse g, AdmissionTravail a, List<Controle> controles, List<SuiviTravail> suivis, boolean vih, Instant maintenant) {
        List<Alerte> alertes = new ArrayList<>();
        for (Controle c : controles) {
            if (c.classe() == Classe.REFERENCE) alertes.add(new Alerte(Niveau.DANGER, "Admission · " + c.parametre() + " (" + c.valeur() + ") : " + c.conduite()));
            else if (c.classe() == Classe.ALERTE) alertes.add(new Alerte(Niveau.ATTENTION, "Admission · " + c.parametre() + " (" + c.valeur() + ") : " + c.conduite()));
        }
        if (!suivis.isEmpty()) {
            SuiviTravail dernier = suivis.get(suivis.size() - 1);
            List<String> valeurs = colonne(dernier, suivis, g.getParite());
            if (!valeurs.isEmpty()) alertes.add(new Alerte(Niveau.DANGER, "Partographe " + HEURE.format(dernier.getFaiteLe()) + " : " + String.join(", ", valeurs) + "."));
            String stagnation = stagnation(dernier, suivis, maintenant);
            if (stagnation != null && valeurs.stream().noneMatch(v -> v.startsWith("Pas de progrès"))) alertes.add(new Alerte(Niveau.DANGER, stagnation + " : réévaluer, décision partagée."));
            String deuxieme = deuxiemeStade(suivis, maintenant, g.getParite());
            if (deuxieme != null) alertes.add(new Alerte(Niveau.DANGER, deuxieme + " : extraction instrumentale ou césarienne."));
        }
        Instant prochain = prochainControle(a, suivis);
        long retard = Duration.between(prochain, maintenant).toMinutes();
        if (retard > 0 && Duration.between(a.getAdmiseLe(), maintenant).toHours() < 72) {
            alertes.add(new Alerte(Niveau.ATTENTION, "Contrôle du travail en retard de " + duree(retard) + " (attendu à " + HEURE.format(prochain) + ")."));
        }
        Instant rupture = a.getRuptureMembranes();
        if (rupture != null && Duration.between(rupture, maintenant).toHours() >= 12 && Duration.between(rupture, maintenant).toHours() < 96) {
            alertes.add(new Alerte(Niveau.DANGER, "Membranes rompues depuis " + Duration.between(rupture, maintenant).toHours() + " h : antibioprophylaxie."));
        }
        if (vih) alertes.add(new Alerte(Niveau.ATTENTION, "PTME en salle : poursuivre les ARV, éviter la rupture artificielle des membranes et l’épisiotomie systématique, prophylaxie de l’enfant à la naissance."));
        return alertes;
    }

    static String duree(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        return h == 0 ? m + " min" : h + " h" + (m == 0 ? "" : String.format(" %02d", m));
    }

    private static Controle ok(String groupe, String parametre, String valeur) { return new Controle(groupe, parametre, valeur, Classe.NORMAL, null); }

    private static Controle nr(String groupe, String parametre) { return new Controle(groupe, parametre, "—", Classe.NON_RENSEIGNE, null); }
}
