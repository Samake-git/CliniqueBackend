package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Suites de couches immédiates : surveillance de la mère et de l'enfant pendant les six heures qui suivent l'accouchement
 * (tension, pouls, température, globe utérin, saignements, miction, tétée).
 */
@Entity
@Table(name = "surveillance_post_partum", indexes = @Index(name = "idx_surveillance_pp_grossesse", columnList = "tenant_id, grossesse_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SurveillancePostPartum extends StructureEntity {
    /** Durée des suites de couches immédiates, en minutes. */
    static final int DUREE_MINUTES = 6 * 60;

    public enum Globe { BIEN_FORME, MOU, NON_EVALUE }
    public enum Saignement { NORMAL, ABONDANT, TRES_ABONDANT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Column(nullable = false)
    private Instant faiteLe;
    private int minutesApres;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Integer pouls;
    private Double temperature;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Globe globe;
    @Enumerated(EnumType.STRING)
    @Column(length = 14)
    private Saignement saignement;
    private Boolean miction;
    private Boolean teteeEnfant;
    @Column(length = 300)
    private String etatEnfant;
    @Column(length = 500)
    private String observations;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;

    SurveillancePostPartum(Grossesse grossesse, Long auteur, String auteurNom) {
        this.grossesse = grossesse;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    void renseigner(Instant faiteLe, int minutesApres, Integer systolique, Integer diastolique, Integer pouls, Double temperature, Globe globe,
                    Saignement saignement, Boolean miction, Boolean tetee, String etatEnfant, String observations) {
        this.faiteLe = faiteLe;
        this.minutesApres = minutesApres;
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.pouls = pouls;
        this.temperature = temperature;
        this.globe = globe;
        this.saignement = saignement;
        this.miction = miction;
        this.teteeEnfant = tetee;
        this.etatEnfant = etatEnfant;
        this.observations = observations;
    }

    /** Signe de danger relevé pendant la surveillance. */
    public boolean danger() {
        return (tensionSystolique != null && (tensionSystolique >= 160 || tensionSystolique < 90 || tensionDiastolique >= 110))
                || (pouls != null && pouls > 110) || (temperature != null && temperature >= 38) || globe == Globe.MOU
                || saignement == Saignement.TRES_ABONDANT;
    }
}
