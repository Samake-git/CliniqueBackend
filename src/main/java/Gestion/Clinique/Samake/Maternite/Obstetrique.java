package Gestion.Clinique.Samake.Maternite;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Référentiels cliniques de la maternité : antécédents par grande famille, plaintes de la femme enceinte, conseils donnés en
 * CPN et complications de l'accouchement. Les choix sont enregistrés sous forme de codes séparés par des virgules.
 */
public final class Obstetrique {
    private Obstetrique() { }

    public enum Famille {
        MEDICAL("Médicaux"), CHIRURGICAL("Chirurgicaux"), OBSTETRICAL("Obstétricaux"), GYNECOLOGIQUE("Gynécologiques"),
        FAMILIAL("Familiaux"), MODE_DE_VIE("Mode de vie");

        public final String libelle;

        Famille(String libelle) { this.libelle = libelle; }
    }

    /** Grands types d'antécédents à cocher à l'ouverture du dossier ou en consultation. */
    public enum Antecedent {
        HTA(Famille.MEDICAL, "Hypertension artérielle"), DIABETE(Famille.MEDICAL, "Diabète"),
        DREPANOCYTOSE(Famille.MEDICAL, "Drépanocytose"), ASTHME(Famille.MEDICAL, "Asthme"),
        CARDIOPATHIE(Famille.MEDICAL, "Cardiopathie"), VIH(Famille.MEDICAL, "Infection à VIH"),
        HEPATITE_B(Famille.MEDICAL, "Hépatite B"), TUBERCULOSE(Famille.MEDICAL, "Tuberculose"),
        EPILEPSIE(Famille.MEDICAL, "Épilepsie"), NEPHROPATHIE(Famille.MEDICAL, "Maladie rénale"),
        THYROIDE(Famille.MEDICAL, "Maladie de la thyroïde"), ANEMIE_CHRONIQUE(Famille.MEDICAL, "Anémie chronique"),
        TRANSFUSION(Famille.MEDICAL, "Transfusion sanguine"), ALLERGIE(Famille.MEDICAL, "Allergie médicamenteuse"),
        CESARIENNE(Famille.CHIRURGICAL, "Césarienne"), MYOMECTOMIE(Famille.CHIRURGICAL, "Myomectomie"),
        CHIRURGIE_PELVIENNE(Famille.CHIRURGICAL, "Autre chirurgie pelvienne ou abdominale"),
        CERCLAGE(Famille.CHIRURGICAL, "Cerclage du col"),
        AVORTEMENT(Famille.OBSTETRICAL, "Avortement spontané ou provoqué"), GEU(Famille.OBSTETRICAL, "Grossesse extra-utérine"),
        MORT_NE(Famille.OBSTETRICAL, "Mort-né"), DECES_NEONATAL(Famille.OBSTETRICAL, "Décès néonatal"),
        PREMATURITE(Famille.OBSTETRICAL, "Accouchement prématuré"), PRE_ECLAMPSIE(Famille.OBSTETRICAL, "Pré-éclampsie ou éclampsie"),
        HEMORRAGIE(Famille.OBSTETRICAL, "Hémorragie de la délivrance"), MACROSOMIE(Famille.OBSTETRICAL, "Enfant de plus de 4 kg"),
        DYSTOCIE(Famille.OBSTETRICAL, "Dystocie, accouchement difficile"), MALFORMATION(Famille.OBSTETRICAL, "Enfant malformé"),
        GROSSESSE_MULTIPLE(Famille.OBSTETRICAL, "Grossesse gémellaire"),
        INFERTILITE(Famille.GYNECOLOGIQUE, "Infertilité"), FIBROME(Famille.GYNECOLOGIQUE, "Fibrome utérin"),
        FISTULE(Famille.GYNECOLOGIQUE, "Fistule obstétricale"), IST(Famille.GYNECOLOGIQUE, "Infection sexuellement transmissible"),
        EXCISION(Famille.GYNECOLOGIQUE, "Mutilation génitale (excision)"),
        FAMILLE_HTA(Famille.FAMILIAL, "Hypertension dans la famille"), FAMILLE_DIABETE(Famille.FAMILIAL, "Diabète dans la famille"),
        FAMILLE_JUMEAUX(Famille.FAMILIAL, "Jumeaux dans la famille"), FAMILLE_DREPANOCYTOSE(Famille.FAMILIAL, "Drépanocytose dans la famille"),
        TABAC(Famille.MODE_DE_VIE, "Tabac"), ALCOOL(Famille.MODE_DE_VIE, "Alcool"), TRAVAIL_PENIBLE(Famille.MODE_DE_VIE, "Travail pénible");

        public final Famille famille;
        public final String libelle;

        Antecedent(Famille famille, String libelle) {
            this.famille = famille;
            this.libelle = libelle;
        }
    }

    /** Ce qui gêne la femme en arrivant, avant l'examen. Les plaintes « danger » déclenchent une alerte. */
    public enum Plainte {
        AUCUNE("Aucune plainte", false), NAUSEES_VOMISSEMENTS("Nausées, vomissements", false),
        DOULEURS_ABDOMINALES("Douleurs du bas-ventre", false), CONTRACTIONS("Contractions", true),
        SAIGNEMENTS("Saignements vaginaux", true), PERTE_LIQUIDE("Perte de liquide", true),
        PERTES_VAGINALES("Pertes blanches, démangeaisons", false), BRULURES_MICTIONNELLES("Brûlures en urinant", false),
        CEPHALEES("Maux de tête", true), TROUBLES_VISUELS("Troubles de la vue", true), FIEVRE("Fièvre", true),
        CONVULSIONS("Convulsions", true), MOUVEMENTS_DIMINUES("Bébé bouge moins", true), OEDEMES("Gonflement des pieds ou du visage", false),
        ESSOUFFLEMENT("Essoufflement", true), VERTIGES_FATIGUE("Vertiges, fatigue", false), DOULEURS_LOMBAIRES("Douleurs du dos", false),
        CONSTIPATION("Constipation, brûlures d’estomac", false), TOUX("Toux", false);

        public final String libelle;
        public final boolean danger;

        Plainte(String libelle, boolean danger) {
            this.libelle = libelle;
            this.danger = danger;
        }
    }

    /** Conseils donnés pendant la CPN, notamment pour préparer l'accouchement. */
    public enum Conseil {
        PLAN_ACCOUCHEMENT("Plan d’accouchement : lieu, date prévue, personne qui accompagne"),
        SIGNES_DANGER("Signes de danger : saignement, maux de tête, convulsions, fièvre, perte des eaux, bébé qui ne bouge plus"),
        TRANSPORT("Moyen de transport prévu en cas d’urgence"), EPARGNE("Épargne pour l’accouchement et les urgences"),
        DONNEUR_SANG("Donneur de sang identifié dans la famille"), KIT_ACCOUCHEMENT("Kit d’accouchement : pagnes, layette, savon"),
        VENIR_AU_DEBUT("Venir dès le début du travail, ne pas accoucher à domicile"),
        NUTRITION("Alimentation variée, repas supplémentaire"), FER("Prendre le fer et l’acide folique chaque jour"),
        MILDA("Dormir sous moustiquaire imprégnée"), HYGIENE("Hygiène corporelle et des mains"),
        REPOS("Repos, éviter les travaux pénibles"), AUTOMEDICATION("Pas de médicament sans avis médical"),
        DEPISTAGE_VIH("Dépistage du VIH pour elle et son partenaire"),
        ALLAITEMENT("Mise au sein dans l’heure, allaitement exclusif jusqu’à 6 mois"),
        PF_POST_PARTUM("Planification familiale après l’accouchement, espacer les naissances d’au moins 2 ans"),
        CPN_SUIVANTE("Revenir au prochain rendez-vous de CPN"), CPON("Revenir aux consultations après l’accouchement");

        public final String libelle;

        Conseil(String libelle) { this.libelle = libelle; }
    }

    /** Complications de l'accouchement et du post-partum immédiat. */
    public enum Complication {
        HPP("Hémorragie du post-partum"), RETENTION_PLACENTAIRE("Rétention placentaire"), RUPTURE_UTERINE("Rupture utérine"),
        PRE_ECLAMPSIE_SEVERE("Pré-éclampsie sévère"), ECLAMPSIE("Éclampsie"), TRAVAIL_PROLONGE("Travail prolongé ou dystocique"),
        DYSTOCIE_EPAULES("Dystocie des épaules"), PROCIDENCE_CORDON("Procidence du cordon"), SOUFFRANCE_FOETALE("Souffrance fœtale aiguë"),
        INFECTION("Infection, fièvre pendant le travail"), ANEMIE_SEVERE("Anémie sévère"), INVERSION_UTERINE("Inversion utérine");

        public final String libelle;

        Complication(String libelle) { this.libelle = libelle; }
    }

    static <E extends Enum<E>> String coder(Collection<E> valeurs) {
        if (valeurs == null) return null;
        String code = valeurs.stream().filter(Objects::nonNull).map(Enum::name).distinct().sorted().collect(Collectors.joining(","));
        return code.isEmpty() ? null : code;
    }

    static <E extends Enum<E>> Set<E> decoder(String code, Class<E> type) {
        Set<E> valeurs = EnumSet.noneOf(type);
        if (code == null || code.isBlank()) return valeurs;
        for (String nom : code.split(",")) {
            Arrays.stream(type.getEnumConstants()).filter(e -> e.name().equals(nom.trim())).findFirst().ifPresent(valeurs::add);
        }
        return valeurs;
    }
}
