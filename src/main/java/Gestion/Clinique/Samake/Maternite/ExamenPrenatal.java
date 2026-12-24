package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Résultat d'un examen du bilan prénatal standard, centralisé dans le dossier de grossesse. Un examen peut être refait. */
@Entity
@Table(name = "examen_prenatal", indexes = @Index(name = "idx_examen_prenatal_grossesse", columnList = "tenant_id, grossesse_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExamenPrenatal extends StructureEntity {
    /** Bilan prénatal standard : examens recommandés et moment conseillé. */
    public enum Code {
        GROUPE_RHESUS("Groupe sanguin et rhésus", "1re CPN", true), NFS("Hémoglobine / NFS", "1re CPN, puis 3e trimestre", true),
        GLYCEMIE("Glycémie à jeun", "1re CPN", true), HGPO("Test de tolérance au glucose (HGPO)", "24 à 28 SA si risque", false),
        VIH("Sérologie VIH", "1re CPN, puis 3e trimestre", true), SYPHILIS("Syphilis (TPHA / VDRL / test rapide)", "1re CPN", true),
        AGHBS("Hépatite B (AgHBs)", "1re CPN", true), HEPATITE_C("Hépatite C", "Si risque", false),
        TOXOPLASMOSE("Toxoplasmose", "1re CPN", false), RUBEOLE("Rubéole", "1re CPN", false),
        ELECTROPHORESE("Électrophorèse de l’hémoglobine", "1re CPN", false), EMMEL("Test d’Emmel (falciformation)", "1re CPN", false),
        ALBUMINE_SUCRE("Albumine et sucre dans les urines", "Chaque CPN", true), ECBU("ECBU (examen des urines)", "1re CPN et si signes", false),
        PALUDISME("Paludisme (TDR ou goutte épaisse)", "Si fièvre", false), SELLES("Examen des selles (KAOP)", "1re CPN", false),
        CREATININE("Créatinine", "Si HTA", false), ECHO_T1("Échographie du 1er trimestre (datation)", "11 à 14 SA", true),
        ECHO_T2("Échographie du 2e trimestre (morphologie)", "20 à 24 SA", true),
        ECHO_T3("Échographie du 3e trimestre (croissance, présentation)", "32 à 34 SA", true);

        public final String libelle;
        public final String moment;
        /** Examen du bilan minimum, signalé tant qu'il n'est pas fait. */
        public final boolean essentiel;

        Code(String libelle, String moment, boolean essentiel) {
            this.libelle = libelle;
            this.moment = moment;
            this.essentiel = essentiel;
        }
    }

    public enum Interpretation { NORMAL, ANORMAL, POSITIF, NEGATIF, EN_ATTENTE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Code code;
    @Column(nullable = false)
    private LocalDate faitLe;
    @Column(length = 200)
    private String resultat;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Interpretation interpretation;
    @Column(length = 500)
    private String commentaire;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;

    ExamenPrenatal(Grossesse grossesse, Long auteur, String auteurNom) {
        this.grossesse = grossesse;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    void renseigner(Code code, LocalDate faitLe, String resultat, Interpretation interpretation, String commentaire) {
        this.code = code;
        this.faitLe = faitLe;
        this.resultat = resultat;
        this.interpretation = interpretation;
        this.commentaire = commentaire;
    }

    public boolean positif() { return interpretation == Interpretation.POSITIF || interpretation == Interpretation.ANORMAL; }
}
