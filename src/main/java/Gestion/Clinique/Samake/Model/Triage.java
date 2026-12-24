package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"ticket_id", "revision"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Triage extends StructureEntity  {
    public enum Priorite { ROUTINE, PRIORITAIRE, URGENTE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;
    @Column(nullable = false)
    private int revision;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Priorite priorite;
    private Double temperature;
    private Integer systolique;
    private Integer diastolique;
    private Integer pouls;
    private Integer saturation;
    /** Poids en kilogrammes. */
    private Double poids;
    /** Taille en centimètres. */
    private Integer taille;
    /** Fréquence respiratoire en cycles par minute. */
    private Integer frequenceRespiratoire;
    /** Glycémie capillaire en g/L. */
    private Double glycemie;
    @Column(length = 2000)
    private String observations;
    @Column(length = 2000)
    private String soins;
    @Column(length = 500)
    private String motifCorrection;
    @Column(nullable = false)
    private Instant dateSaisie;
    @Column(nullable = false)
    private Long auteurId;

    public Triage(Ticket ticket, int revision, Priorite priorite, Double temperature, Integer systolique,
                  Integer diastolique, Integer pouls, Integer saturation, String observations,
                  String soins, String motifCorrection, Long auteurId) {
        this.ticket = ticket;
        this.revision = revision;
        this.priorite = priorite;
        this.temperature = temperature;
        this.systolique = systolique;
        this.diastolique = diastolique;
        this.pouls = pouls;
        this.saturation = saturation;
        this.observations = observations;
        this.soins = soins;
        this.motifCorrection = motifCorrection;
        this.auteurId = auteurId;
        this.dateSaisie = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    /** Mensurations et constantes complémentaires, facultatives. */
    public Triage avecMesures(Double poids, Integer taille, Integer frequenceRespiratoire, Double glycemie) {
        this.poids = poids;
        this.taille = taille;
        this.frequenceRespiratoire = frequenceRespiratoire;
        this.glycemie = glycemie;
        return this;
    }

    /** Indice de masse corporelle, quand le poids et la taille sont connus. */
    public Double getImc() {
        if (poids == null || taille == null || taille <= 0) return null;
        double metres = taille / 100.0;
        return Math.round(poids / (metres * metres) * 10) / 10.0;
    }
}
