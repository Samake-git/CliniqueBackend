package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une unité consommée par une structure (un ticket, une consultation, une analyse…), base de la facturation à l'usage.
 * Écrite automatiquement à la création de l'acte, dans la même transaction (voir {@link CompteurUsage}) :
 * un acte annulé par une erreur n'est pas compté, et un acte n'est jamais compté deux fois.
 */
@Entity
@Table(name = "consommation_usage",
    uniqueConstraints = @UniqueConstraint(name = "uk_consommation_acte", columnNames = {"structure_id", "module_structure", "reference"}),
    indexes = @Index(name = "ix_consommation_structure_jour", columnList = "structure_id, jour"))
@Getter
@Setter
public class ConsommationUsage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    @Enumerated(EnumType.STRING)
    @Column(name = "module_structure", nullable = false, length = 40)
    private ModuleStructure module;
    /** Identifiant de l'acte compté (identifiant du ticket, de la consultation…). */
    @Column(nullable = false, length = 64)
    private String reference;
    /** Jour de l'acte, heure de Bamako. */
    @Column(nullable = false)
    private LocalDate jour;
    @Column(name = "enregistre_le", nullable = false)
    private Instant enregistreLe;
}
