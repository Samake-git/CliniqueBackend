package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Demande d'activation ou de résiliation d'un module, faite par l'administrateur d'une structure. */
@Entity
@Table(name = "demande_module", indexes = @Index(name = "ix_demande_module_structure", columnList = "structure_id, statut"))
@Getter
@Setter
public class DemandeModule {
    public enum Type { ACTIVATION, RESILIATION }
    public enum Statut {
        /** Activation : en attente du paiement de sa facture. */
        EN_ATTENTE_PAIEMENT,
        /** Résiliation : prendra effet à la date d'effet (fin de la période payée). */
        PROGRAMMEE,
        APPLIQUEE,
        ANNULEE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ModuleStructure module;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Statut statut;
    private Long factureId;
    private LocalDate dateEffet;
    @Column(nullable = false)
    private Instant creeLe;
    @Column(length = 255)
    private String creePar;
    private Instant traiteeLe;
    @Column(length = 255)
    private String commentaire;

    public boolean enCours() { return statut == Statut.EN_ATTENTE_PAIEMENT || statut == Statut.PROGRAMMEE; }
}
