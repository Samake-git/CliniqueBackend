package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Model.Medicament;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

/**
 * Ligne du plan de soins d'un séjour : un médicament à administrer ou un soin infirmier, avec ses horaires.
 * Un médicament fourni par la structure est déstocké et facturé à chaque prise ; un médicament acheté dehors
 * par le patient ou sa famille est seulement administré et tracé.
 */
@Entity
@Table(name = "ligne_traitement")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LigneTraitement extends StructureEntity {
    public enum Type { MEDICAMENT, SOIN }
    public enum Provenance { STRUCTURE, PATIENT }
    public enum Voie { ORALE, INTRAVEINEUSE, INTRAMUSCULAIRE, SOUS_CUTANEE, CUTANEE, INHALEE, RECTALE, AUTRE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sejour_id", nullable = false)
    private Sejour sejour;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;
    @Column(nullable = false, length = 160)
    private String libelle;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "medicament_id")
    private Medicament medicament;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Provenance provenance;
    @Column(length = 60)
    private String dose;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Voie voie;
    /** Horaires « HH:mm » séparés par des virgules ; vide = si besoin. */
    @Column(length = 120)
    private String horaires;
    private int quantiteParPrise;
    private long tarif;
    @Column(nullable = false)
    private LocalDate debut;
    private LocalDate fin;
    @Column(length = 300)
    private String instructions;
    @Column(length = 120)
    private String prescripteur;
    private Long creePar;
    private Instant creeLe;
    private Instant arreteLe;
    private Long arretePar;
    @Column(length = 300)
    private String motifArret;

    LigneTraitement(Sejour sejour, Type type, String libelle, Medicament medicament, Provenance provenance, String dose, Voie voie,
                    String horaires, int quantiteParPrise, long tarif, LocalDate debut, LocalDate fin, String instructions,
                    String prescripteur, Long creePar) {
        this.sejour = sejour;
        this.type = type;
        this.libelle = libelle;
        this.medicament = medicament;
        this.provenance = provenance;
        this.dose = dose;
        this.voie = voie;
        this.horaires = horaires;
        this.quantiteParPrise = quantiteParPrise;
        this.tarif = tarif;
        this.debut = debut;
        this.fin = fin;
        this.instructions = instructions;
        this.prescripteur = prescripteur;
        this.creePar = creePar;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    public List<LocalTime> listeHoraires() {
        if (horaires == null || horaires.isBlank()) return List.of();
        return Arrays.stream(horaires.split(",")).map(LocalTime::parse).toList();
    }

    public boolean siBesoin() { return listeHoraires().isEmpty(); }

    public boolean arretee() { return arreteLe != null; }

    /** La ligne couvre-t-elle cette date (bornes incluses), sans tenir compte de l'arrêt ? */
    public boolean couvre(LocalDate jour) { return !jour.isBefore(debut) && (fin == null || !jour.isAfter(fin)); }

    /** Une prise prévue à cet instant est-elle due (ligne pas encore arrêtée à ce moment) ? */
    public boolean due(Instant prevue) { return arreteLe == null || prevue.isBefore(arreteLe); }

    /** Facturée et déstockée à chaque prise : médicament fourni par la structure. */
    public boolean fourniParStructure() { return type == Type.MEDICAMENT && provenance == Provenance.STRUCTURE; }

    void arreter(Long auteur, String motif) {
        this.arreteLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        this.arretePar = auteur;
        this.motifArret = motif;
    }
}
