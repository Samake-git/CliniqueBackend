package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;
import java.time.LocalDate;

/** Relevé des prises en charge d'une période envoyé à un organisme pour remboursement. */
@Entity
@Table(name = "bordereau_assurance", uniqueConstraints = @UniqueConstraint(name = "uk_bordereau_numero",
        columnNames = {"tenant_id", "numero"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Bordereau extends StructureEntity {
    public enum Statut { EN_PREPARATION, ENVOYE, REGLE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 30)
    private String numero;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organisme_id", nullable = false)
    private Organisme organisme;
    @Column(nullable = false)
    private LocalDate debut;
    @Column(nullable = false)
    private LocalDate fin;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.EN_PREPARATION;
    private Instant creeLe;
    private Long creePar;
    private Instant envoyeLe;
    private LocalDate echeance;
    private Instant regleLe;

    public Bordereau(String numero, Organisme organisme, LocalDate debut, LocalDate fin, Long creePar) {
        this.numero = numero;
        this.organisme = organisme;
        this.debut = debut;
        this.fin = fin;
        this.creePar = creePar;
        this.creeLe = Instant.now();
    }

    public void envoyer(LocalDate aujourdhui) {
        this.statut = Statut.ENVOYE;
        this.envoyeLe = Instant.now();
        this.echeance = aujourdhui.plusDays(organisme.getDelaiPaiementJours());
    }

    public void solder(boolean solde) {
        if (statut == Statut.EN_PREPARATION) return;
        this.statut = solde ? Statut.REGLE : Statut.ENVOYE;
        this.regleLe = solde ? Instant.now() : null;
    }
}
