package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.Accouchement.EtatMere;
import Gestion.Clinique.Samake.Maternite.Accouchement.Mode;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Presentation;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Proteinurie;
import Gestion.Clinique.Samake.Maternite.ExamenPrenatal.Code;
import Gestion.Clinique.Samake.Maternite.ExamenPrenatal.Interpretation;
import Gestion.Clinique.Samake.Maternite.Grossesse.Risque;
import Gestion.Clinique.Samake.Maternite.MaterniteService.Alerte;
import Gestion.Clinique.Samake.Maternite.MaterniteService.Niveau;
import Gestion.Clinique.Samake.Maternite.NouveauNe.Issue;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Plainte;
import Gestion.Clinique.Samake.Model.Patient;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Points d'attention de la maternité, recalculés à chaque lecture : grossesse (tension, BCF, hauteur utérine, présentation,
 * plaintes, TPI, VAT, calendrier des CPN, bilans, PTME), accouchement, suites de couches et CPoN.
 */
final class AlertesMaternite {
    static final int SEMAINE = 7;
    /** Calendrier OMS 2016 des contacts prénatals, en semaines d'aménorrhée. */
    static final int[] CALENDRIER_OMS = {12, 20, 26, 30, 34, 36, 38, 40};
    /** Hauteur utérine au-delà de laquelle une alerte est levée, quel que soit le terme. */
    static final int HU_MAXIMUM = 35;
    /** Hauteur utérine en dessous de laquelle une grossesse à terme est suspecte. */
    static final int HU_MINIMUM_TERME = 19;
    /** Fenêtre de la première dose de TPI (SP) : dès 13 SA, avant 15 SA révolues. */
    static final int TPI_DEBUT_SA = 13;
    static final int TPI_LIMITE_SA = 15;
    /** Écart minimal entre deux doses de VAT, selon la dose à donner (index = dose). */
    static final int[] VAT_ECART_JOURS = {0, 0, 28, 182, 365, 365};
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    private AlertesMaternite() { }

    static List<Alerte> grossesse(Grossesse g, Patient p, List<ConsultationPrenatale> cpn, List<ExamenPrenatal> examens, SuiviPtme ptme,
                                  int age, LocalDate aujourdHui) {
        List<Alerte> alertes = new ArrayList<>();
        ConsultationPrenatale derniere = cpn.isEmpty() ? null : cpn.get(cpn.size() - 1);
        if (age >= 42 * SEMAINE) alertes.add(danger("Terme dépassé : " + sa(age) + "."));
        else if (age >= 41 * SEMAINE) alertes.add(danger("41 SA atteintes : organiser la prise en charge du terme."));
        else if (age >= 37 * SEMAINE) alertes.add(info("Grossesse à terme."));
        if (derniere != null) examen(derniere, age, aujourdHui, alertes);
        else if (age >= 16 * SEMAINE) alertes.add(attention("Aucune consultation prénatale enregistrée."));
        calendrier(cpn, age, alertes);
        tpi(cpn, age, aujourdHui, alertes);
        vat(g, cpn, age, alertes);
        bilans(g, cpn, examens, age, ptme, alertes);
        ptmeGrossesse(ptme, age, alertes);
        Set<Risque> risques = g.risques();
        Integer ageMere = p.getAgeActuel();
        if (ageMere != null && (ageMere < 18 || ageMere > 35) && !risques.contains(Risque.AGE_EXTREME)) {
            alertes.add(attention("Âge maternel à risque : " + ageMere + " ans."));
        }
        Integer intervalle = g.intervalleMois();
        if (intervalle != null && intervalle < 24) {
            alertes.add(attention("Intervalle intergénésique court : " + intervalle + " mois depuis le dernier accouchement."));
        }
        if (!risques.isEmpty()) {
            alertes.add(attention("Grossesse à risque : " + risques.stream().map(r -> r.libelle).collect(Collectors.joining(", ")) + "."));
        }
        return trier(alertes);
    }

    private static void examen(ConsultationPrenatale c, int ageActuel, LocalDate aujourdHui, List<Alerte> alertes) {
        Integer sys = c.getTensionSystolique();
        Integer dia = c.getTensionDiastolique();
        boolean hta = sys != null && (sys >= 140 || dia >= 90);
        boolean proteines = c.getProteinurie() != null && c.getProteinurie().compareTo(Proteinurie.DEUX_CROIX) >= 0;
        if (hta && proteines) alertes.add(danger("Suspicion de pré-éclampsie : TA " + sys + "/" + dia + " et protéinurie."));
        else if (hta) alertes.add(danger("Tension élevée à la dernière CPN : " + sys + "/" + dia + " mmHg."));
        else if (proteines) alertes.add(attention("Protéinurie à la dernière CPN."));
        if (Boolean.TRUE.equals(c.getGlycosurie())) alertes.add(attention("Sucre dans les urines : contrôler la glycémie."));
        if (c.getTemperature() != null && c.getTemperature() >= 38) alertes.add(danger("Fièvre à la dernière CPN : " + c.getTemperature() + " °C."));
        Integer bcf = c.getBruitsCoeur();
        if (bcf != null && (bcf < 110 || bcf > 160)) {
            alertes.add(danger("Bruits du cœur fœtal anormaux : " + bcf + "/min (normal 110 à 160)."));
        }
        int saCpn = c.getAgeGestationnel() / SEMAINE;
        if (Boolean.FALSE.equals(c.getMouvementsActifs()) && saCpn >= 22) alertes.add(danger("Mouvements fœtaux non perçus à " + saCpn + " SA."));
        Double hb = c.getHemoglobine();
        if (hb != null && hb < 7) alertes.add(danger("Anémie sévère : Hb " + hb + " g/dL."));
        else if (hb != null && hb < 11) alertes.add(attention("Anémie : Hb " + hb + " g/dL."));
        Integer hu = c.getHauteurUterine();
        if (hu != null) {
            if (hu > HU_MAXIMUM) {
                alertes.add(danger("Hauteur utérine de " + hu + " cm (plus de " + HU_MAXIMUM
                        + " cm) : rechercher une macrosomie, un hydramnios ou une grossesse multiple."));
            } else if (saCpn >= 37 && hu < HU_MINIMUM_TERME) {
                alertes.add(danger("Hauteur utérine de " + hu + " cm à terme (moins de " + HU_MINIMUM_TERME
                        + " cm) : rechercher un retard de croissance, un oligoamnios ou une erreur de terme."));
            } else if (saCpn >= 20 && saCpn <= 36 && Math.abs(hu - (saCpn - 4)) > 4) {
                alertes.add(attention("Hauteur utérine discordante : " + hu + " cm à " + saCpn + " SA (attendu " + (saCpn - 4) + " cm environ)."));
            }
        }
        Presentation pres = c.getPresentation();
        if (pres != null && saCpn >= 36) {
            if (pres == Presentation.TRANSVERSE) {
                alertes.add(danger("Présentation transverse à " + saCpn + " SA : pas d’accouchement par voie basse, césarienne à prévoir."));
            } else if (pres == Presentation.CEPHALIQUE_FRONT) {
                alertes.add(danger("Présentation du front à " + saCpn + " SA : dystocique, accouchement en milieu chirurgical."));
            } else if (pres.defechie()) {
                alertes.add(attention(pres.libelle + " à " + saCpn + " SA : accouchement en milieu équipé."));
            } else if (pres.siege()) {
                alertes.add(attention(pres.libelle + " à " + saCpn + " SA : discuter la voie d’accouchement, accoucher en maternité équipée."));
            }
        }
        List<String> dangers = c.listePlaintes().stream().filter(pl -> pl.danger).map(pl -> pl.libelle.toLowerCase(Locale.FRENCH)).toList();
        if (!dangers.isEmpty()) alertes.add(danger("Signes de danger signalés à la CPN du " + JOUR.format(c.getFaiteLe()) + " : "
                + String.join(", ", dangers) + "."));
        if (c.getProchainRendezVous() != null && c.getProchainRendezVous().isBefore(aujourdHui) && ageActuel < 42 * SEMAINE) {
            alertes.add(attention("Rendez-vous de CPN manqué (prévu le " + JOUR.format(c.getProchainRendezVous()) + ") : rappeler la patiente."));
        }
    }

    /** Contacts attendus selon le calendrier OMS : un retard est signalé sans bloquer la saisie des CPN tardives ou irrégulières. */
    static int cpnAttendues(int age) {
        int sa = age / SEMAINE;
        return (int) Arrays.stream(CALENDRIER_OMS).filter(s -> s <= sa).count();
    }

    static Integer prochainContact(int age) {
        int sa = age / SEMAINE;
        return Arrays.stream(CALENDRIER_OMS).filter(s -> s > sa).boxed().findFirst().orElse(null);
    }

    private static void calendrier(List<ConsultationPrenatale> cpn, int age, List<Alerte> alertes) {
        if (cpn.isEmpty()) return;
        int premiere = cpn.get(0).getAgeGestationnel() / SEMAINE;
        if (premiere > 16) alertes.add(info("Première CPN tardive (à " + premiere + " SA) : faire le bilan prénatal complet et rattraper les préventions."));
        int attendues = cpnAttendues(age);
        if (cpn.size() < attendues) {
            alertes.add(info(cpn.size() + " CPN faite(s) sur " + attendues + " attendue(s) à ce terme (calendrier OMS de 8 contacts) : "
                    + "continuer le suivi et fixer le prochain rendez-vous."));
        }
    }

    private static void tpi(List<ConsultationPrenatale> cpn, int age, LocalDate aujourdHui, List<Alerte> alertes) {
        if (age < TPI_DEBUT_SA * SEMAINE || age >= 40 * SEMAINE) return;
        Optional<ConsultationPrenatale> dernier = cpn.stream().filter(c -> c.getDosePaludisme() != null).reduce((a, b) -> b);
        if (dernier.isEmpty()) {
            if (age >= TPI_LIMITE_SA * SEMAINE) {
                alertes.add(attention("TPI dose 1 (SP) non donnée : elle se donne dès " + TPI_DEBUT_SA + " SA et avant " + TPI_LIMITE_SA + " SA, à donner sans attendre."));
            } else {
                alertes.add(info("TPI dose 1 (SP) à donner maintenant (entre " + TPI_DEBUT_SA + " et " + TPI_LIMITE_SA + " SA)."));
            }
        } else if (ChronoUnit.DAYS.between(dernier.get().getFaiteLe(), aujourdHui) >= 28) {
            alertes.add(info("TPI dose " + (dernier.get().getDosePaludisme() + 1) + " (SP) à donner : au moins 4 semaines depuis la dernière."));
        }
    }

    private static void vat(Grossesse g, List<ConsultationPrenatale> cpn, int age, List<Alerte> alertes) {
        int recues = Math.max(g.vat(), cpn.stream().map(ConsultationPrenatale::getDoseTetanos).filter(Objects::nonNull).max(Integer::compare).orElse(0));
        if (recues >= 5) return;
        if (recues < 2 && age >= 16 * SEMAINE) {
            alertes.add(attention("Vaccin antitétanique : VAT " + (recues + 1) + " à faire (au moins 2 doses pour protéger le nouveau-né)."));
        } else if (recues >= 2) {
            alertes.add(info("Vaccin antitétanique : " + recues + " dose(s) reçue(s), prochaine VAT " + (recues + 1)
                    + " après " + (VAT_ECART_JOURS[recues + 1] >= 365 ? "1 an" : "6 mois") + "."));
        }
    }

    private static void bilans(Grossesse g, List<ConsultationPrenatale> cpn, List<ExamenPrenatal> examens, int age, SuiviPtme ptme,
                               List<Alerte> alertes) {
        Map<Code, ExamenPrenatal> derniers = new EnumMap<>(Code.class);
        for (ExamenPrenatal e : examens) derniers.put(e.getCode(), e);
        ExamenPrenatal vih = derniers.get(Code.VIH);
        boolean arv = ptme != null && ptme.isSousArv();
        if (vih != null && vih.getInterpretation() == Interpretation.POSITIF && !arv) {
            alertes.add(danger("Sérologie VIH positive : ouvrir le suivi PTME et débuter le traitement ARV."));
        }
        ExamenPrenatal syphilis = derniers.get(Code.SYPHILIS);
        if (syphilis != null && syphilis.positif()) {
            alertes.add(danger("Syphilis positive : traiter la femme et son partenaire (benzathine pénicilline)."));
        }
        ExamenPrenatal aghbs = derniers.get(Code.AGHBS);
        if (aghbs != null && aghbs.positif()) {
            alertes.add(attention("AgHBs positif : vaccin et immunoglobulines contre l’hépatite B pour le nouveau-né dès la naissance."));
        }
        ExamenPrenatal groupe = derniers.get(Code.GROUPE_RHESUS);
        if (groupe != null && (groupe.getInterpretation() == Interpretation.NEGATIF
                || (groupe.getResultat() != null && groupe.getResultat().trim().endsWith("-")))) {
            alertes.add(attention("Rhésus négatif : prévoir l’injection d’anti-D et le contrôle du groupe du nouveau-né."));
        }
        for (ExamenPrenatal e : derniers.values()) {
            if (e.getCode() == Code.VIH || e.getCode() == Code.SYPHILIS || e.getCode() == Code.AGHBS || e.getCode() == Code.GROUPE_RHESUS) continue;
            if (e.positif()) alertes.add(attention(e.getCode().libelle + " : " + (e.getResultat() == null ? "anormal" : e.getResultat()) + "."));
        }
        if (cpn.isEmpty()) return;
        int sa = age / SEMAINE;
        List<String> manquants = Arrays.stream(Code.values()).filter(c -> c.essentiel && !derniers.containsKey(c))
                .filter(c -> c != Code.ECHO_T1 || sa <= 14).filter(c -> c != Code.ECHO_T2 || sa >= 20)
                .filter(c -> c != Code.ECHO_T3 || sa >= 32)
                .filter(c -> c != Code.VIH || ptme == null || ptme.getStatut() == SuiviPtme.StatutVih.NON_TESTEE)
                .map(c -> c.libelle).toList();
        if (!manquants.isEmpty()) alertes.add(info("Bilan prénatal à compléter : " + String.join(", ", manquants) + "."));
    }

    private static void ptmeGrossesse(SuiviPtme ptme, int age, List<Alerte> alertes) {
        if (ptme == null) return;
        if (ptme.getStatut().positive() && !ptme.isSousArv()) alertes.add(danger("PTME : la mère vit avec le VIH et n’est pas sous ARV."));
        if (ptme.getStatut().positive() && ptme.getChargeVirale() != null && ptme.getChargeVirale() >= 1000) {
            alertes.add(danger("PTME : charge virale élevée (" + ptme.getChargeVirale() + " copies/mL), renforcer l’observance."));
        }
        if (ptme.getStatut().positive() && ptme.getObservance() == SuiviPtme.Observance.MAUVAISE) {
            alertes.add(attention("PTME : observance du traitement mauvaise."));
        }
        if (ptme.getStatut() == SuiviPtme.StatutVih.NEGATIVE && ptme.getDateDepistage() != null && age >= 32 * SEMAINE
                && ChronoUnit.WEEKS.between(ptme.getDateDepistage(), LocalDate.now(MaterniteService.ZONE)) >= 12) {
            alertes.add(info("PTME : refaire le test VIH au 3e trimestre."));
        }
    }

    /** Points d'attention après l'accouchement. Les listes nulles (non chargées) ne donnent pas d'alerte de calendrier. */
    static List<Alerte> issue(Grossesse g, Accouchement a, List<NouveauNe> enfants, List<SurveillancePostPartum> surveillances,
                              List<ConsultationPostnatale> suites, SuiviPtme ptme, LocalDate aujourdHui) {
        List<Alerte> alertes = new ArrayList<>();
        if (a == null) return alertes;
        if (a.hemorragie()) alertes.add(danger("Hémorragie du post-partum : " + a.getPerteSanguine() + " mL."));
        if (a.getEtatMere() == EtatMere.DECEDEE) alertes.add(danger("Décès maternel."));
        else if (a.getEtatMere() != EtatMere.BON) alertes.add(attention("Mère sous surveillance ou transférée."));
        a.listeComplications().forEach(c -> alertes.add(danger("Complication : " + c.libelle + ".")));
        if (a.getMode() != Mode.CESARIENNE && a.getUterotonique() != null && !a.gatpa()) {
            alertes.add(attention("GATPA incomplète : utérotonique, traction contrôlée du cordon et massage utérin recommandés."));
        }
        if (Boolean.FALSE.equals(a.getPlacentaComplet())) alertes.add(danger("Placenta incomplet : révision utérine et surveillance du saignement."));
        if (a.getDechirureDegre() != null && a.getDechirureDegre() >= 3) {
            alertes.add(attention("Déchirure du " + a.getDechirureDegre() + "e degré : réparation par un opérateur expérimenté."));
        }
        for (NouveauNe n : enfants) {
            String qui = enfants.size() > 1 ? "Enfant " + n.getRang() + " : " : "Nouveau-né : ";
            if (!n.vivant()) {
                alertes.add(danger(qui + (n.getIssue() == Issue.DECEDE_NEONATAL ? "décès néonatal." : "mort-né.")));
                continue;
            }
            if (n.getApgar5() != null && n.getApgar5() < 7) alertes.add(danger(qui + "Apgar " + n.getApgar5() + " à 5 minutes."));
            if (n.petitPoids()) alertes.add(attention(qui + "petit poids de naissance (" + n.getPoids() + " g) : méthode kangourou."));
            if (n.hypothermie()) alertes.add(danger(qui + "hypothermie (" + n.getTemperature() + " °C) : peau à peau et réchauffement."));
            if (n.getMalformation() != null) alertes.add(attention(qui + "malformation signalée (" + n.getMalformation() + ")."));
            if (Boolean.TRUE.equals(n.getRefere())) alertes.add(attention(qui + "référé vers un service de néonatologie."));
            if (!n.isVitamineK()) alertes.add(info(qui + "vitamine K non notée."));
        }
        if (ptme != null && ptme.getStatut().positive()) {
            if (ptme.getProphylaxieEnfant() == null) alertes.add(danger("PTME : enfant exposé au VIH, débuter la prophylaxie ARV."));
            if (g.getFinLe() != null && ChronoUnit.WEEKS.between(g.getFinLe(), aujourdHui) >= 6
                    && (ptme.getPcrEnfant() == null || ptme.getPcrEnfant() == SuiviPtme.Resultat.NON_FAIT)) {
                alertes.add(attention("PTME : PCR de l’enfant à faire (6 semaines)."));
            }
            if (ptme.getPcrEnfant() == SuiviPtme.Resultat.POSITIF) alertes.add(danger("PTME : PCR de l’enfant positive, référer pour traitement."));
        }
        if (surveillances != null) {
            surveillances.stream().filter(SurveillancePostPartum::danger).reduce((x, y) -> y).ifPresent(s ->
                    alertes.add(danger("Suites de couches : signe de danger à H" + (s.getMinutesApres() / 60) + "+" + (s.getMinutesApres() % 60)
                            + " (tension, pouls, fièvre, utérus mou ou saignement).")));
            long minutes = ChronoUnit.MINUTES.between(a.getSurvenuLe(), java.time.Instant.now());
            if (surveillances.isEmpty() && minutes <= SurveillancePostPartum.DUREE_MINUTES && a.getEtatMere() != EtatMere.DECEDEE) {
                alertes.add(attention("Suites de couches : surveiller la mère toutes les 15 minutes la 1re heure, puis toutes les 30 minutes jusqu’à H6."));
            }
        }
        if (suites != null && g.getFinLe() != null && a.getEtatMere() != EtatMere.DECEDEE) {
            long jours = ChronoUnit.DAYS.between(g.getFinLe(), aujourdHui);
            String prochaine = prochaineCpon(suites, g.getFinLe(), jours);
            if (prochaine != null) alertes.add(info(prochaine));
            suites.stream().reduce((x, y) -> y).ifPresent(c -> cpon(c, alertes));
        }
        return trier(alertes);
    }

    /** Repères OMS des CPoN : J1 à J3, J7 à J14, 6 semaines. */
    private static String prochaineCpon(List<ConsultationPostnatale> suites, LocalDate accouchement, long jours) {
        boolean j3 = suites.stream().anyMatch(c -> c.getJoursApres() <= 3);
        boolean j14 = suites.stream().anyMatch(c -> c.getJoursApres() >= 4 && c.getJoursApres() <= 20);
        boolean s6 = suites.stream().anyMatch(c -> c.getJoursApres() >= 21);
        if (jours > 60) return null;
        if (!j3) return jours <= 3 ? "CPoN 1 à faire avant J3 (au plus tard le " + JOUR.format(accouchement.plusDays(3)) + ")."
                : "CPoN 1 (J1 à J3) non faite : faire la consultation dès que possible.";
        if (!j14 && jours <= 20) return "CPoN 2 à prévoir entre J7 et J14 (du " + JOUR.format(accouchement.plusDays(7)) + " au " + JOUR.format(accouchement.plusDays(14)) + ").";
        if (!s6) return "CPoN de 6 semaines à prévoir vers le " + JOUR.format(accouchement.plusDays(42)) + " (planification familiale).";
        return null;
    }

    private static void cpon(ConsultationPostnatale c, List<Alerte> alertes) {
        Integer sys = c.getTensionSystolique();
        if (sys != null && (sys >= 140 || c.getTensionDiastolique() >= 90)) alertes.add(danger("CPoN : tension élevée " + sys + "/" + c.getTensionDiastolique() + "."));
        if (c.getTemperature() != null && c.getTemperature() >= 38) alertes.add(danger("CPoN : fièvre " + c.getTemperature() + " °C (infection du post-partum ?)."));
        if (c.getLochies() == ConsultationPostnatale.Lochies.FETIDES) alertes.add(danger("CPoN : lochies fétides, rechercher une endométrite."));
        if (c.getSeins() == ConsultationPostnatale.Seins.ABCES) alertes.add(attention("CPoN : abcès du sein."));
        if (c.getCicatrice() == ConsultationPostnatale.Cicatrice.INFECTEE || c.getCicatrice() == ConsultationPostnatale.Cicatrice.DESUNIE) {
            alertes.add(attention("CPoN : cicatrice ou périnée à reprendre."));
        }
        if (Boolean.TRUE.equals(c.getSignesDepression())) alertes.add(attention("CPoN : signes de dépression du post-partum, écouter et orienter."));
        if (c.getHemoglobine() != null && c.getHemoglobine() < 8) alertes.add(attention("CPoN : anémie " + c.getHemoglobine() + " g/dL."));
        if (c.getCordon() == ConsultationPostnatale.Cordon.INFECTE) alertes.add(danger("CPoN : cordon infecté chez l’enfant."));
        if (Boolean.TRUE.equals(c.getIctere())) alertes.add(attention("CPoN : ictère de l’enfant."));
        if (c.getTemperatureEnfant() != null && (c.getTemperatureEnfant() >= 37.5 || c.getTemperatureEnfant() < 36.5)) {
            alertes.add(danger("CPoN : température anormale de l’enfant (" + c.getTemperatureEnfant() + " °C)."));
        }
    }

    static List<Alerte> trier(List<Alerte> alertes) {
        alertes.sort(Comparator.comparing(Alerte::niveau));
        return alertes;
    }

    static String sa(int jours) { return jours / SEMAINE + " SA" + (jours % SEMAINE == 0 ? "" : " + " + jours % SEMAINE + " j"); }

    private static Alerte danger(String texte) { return new Alerte(Niveau.DANGER, texte); }

    private static Alerte attention(String texte) { return new Alerte(Niveau.ATTENTION, texte); }

    private static Alerte info(String texte) { return new Alerte(Niveau.INFO, texte); }

    static String plainte(Plainte p) { return p.libelle; }
}
