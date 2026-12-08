package Gestion.Clinique.Samake.Abonnement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Trace d'un rappel d'échéance : garantit qu'un même rappel n'est envoyé qu'une fois. */
@Entity
@Table(name = "rappel_abonnement", uniqueConstraints = @UniqueConstraint(
    name = "uk_rappel_abonnement", columnNames = {"structure_id", "echeance", "palier"}))
@Getter
@Setter
public class RappelAbonnement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    @Column(nullable = false)
    private LocalDate echeance;
    /** Jours restants avant l'échéance au moment du rappel (négatif après expiration). */
    @Column(nullable = false)
    private int palier;
    @Column(nullable = false)
    private Instant envoyeLe;
    @Column(length = 1000)
    private String destinataires;
    @Column(length = 500)
    private String objet;
    private boolean courrielEnvoye;
}
