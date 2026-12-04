package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/** Passage d’un contrôle : valeur obtenue, écart réduit (z), règles de Westgard déclenchées et action corrective. */
@Getter
@Setter
@Entity
@Table(name = "mesure_controle")
public class MesureControle extends StructureEntity {
    public enum Statut { ACCEPTE, ALERTE, REJETE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "materiel_id", nullable = false)
    private MaterielControle materiel;
    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal valeur;
    @Column(nullable = false, precision = 8, scale = 3)
    private BigDecimal z;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Statut statut;
    /** Règles déclenchées, séparées par des virgules (1-2s, 1-3s, 2-2s, R-4s, 4-1s, 10x). */
    @Column(length = 60)
    private String regles;
    @Column(nullable = false)
    private Instant mesureLe;
    private Long auteur;
    @Column(length = 300)
    private String commentaire;
    @Column(length = 500)
    private String actionCorrective;
    private Instant actionLe;
    private Long actionPar;
}
