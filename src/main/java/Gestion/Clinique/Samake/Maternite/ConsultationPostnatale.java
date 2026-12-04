package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Consultation postnatale (suites de couches) : surveillance de la mère, allaitement et planification familiale. */
@Entity
@Table(name = "consultation_postnatale")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsultationPostnatale extends StructureEntity {
    public enum Lochies { NORMALES, ABONDANTES, FETIDES }
    public enum Allaitement { EXCLUSIF, MIXTE, ARTIFICIEL, DIFFICULTES }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Column(nullable = false)
    private LocalDate faiteLe;
    private int joursApres;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Double temperature;
    private Boolean involutionNormale;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Lochies lochies;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Allaitement allaitement;
    @Column(length = 120)
    private String planification;
    @Column(length = 500)
    private String etatEnfant;
    @Column(length = 1000)
    private String observations;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;

    ConsultationPostnatale(Grossesse grossesse, LocalDate faiteLe, int joursApres, Long auteur, String auteurNom) {
        this.grossesse = grossesse;
        this.faiteLe = faiteLe;
        this.joursApres = joursApres;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Instant.now();
    }

    void examen(Integer systolique, Integer diastolique, Double temperature, Boolean involutionNormale, Lochies lochies,
                Allaitement allaitement, String planification, String etatEnfant, String observations) {
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.temperature = temperature;
        this.involutionNormale = involutionNormale;
        this.lochies = lochies;
        this.allaitement = allaitement;
        this.planification = planification;
        this.etatEnfant = etatEnfant;
        this.observations = observations;
    }
}
