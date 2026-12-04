package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Événement de la vie d’un appareil : maintenance, étalonnage, panne, réparation, mise hors service. */
@Getter
@Setter
@Entity
@Table(name = "intervention_appareil")
public class InterventionAppareil extends StructureEntity {
    public enum Nature { MAINTENANCE, ETALONNAGE, PANNE, REPARATION, MISE_HORS_SERVICE, REMISE_EN_SERVICE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appareil_id", nullable = false)
    private Appareil appareil;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Nature nature;
    @Column(nullable = false)
    private LocalDate effectueLe;
    @Column(nullable = false, length = 500)
    private String description;
    @Column(length = 120)
    private String intervenant;
    private Instant enregistreLe;
    private Long auteur;
}
