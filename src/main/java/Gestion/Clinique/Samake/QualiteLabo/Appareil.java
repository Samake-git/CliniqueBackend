package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Automate ou appareil de laboratoire : état, examens réalisés, maintenance et étalonnage planifiés. */
@Getter
@Setter
@Entity
@Table(name = "appareil_laboratoire")
public class Appareil extends StructureEntity {
    public enum Statut { EN_SERVICE, EN_PANNE, MAINTENANCE, HORS_SERVICE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String nom;
    @Column(length = 80)
    private String fabricant;
    @Column(length = 80)
    private String modele;
    @Column(length = 80)
    private String numeroSerie;
    @Column(length = 60)
    private String section;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.EN_SERVICE;
    private LocalDate miseEnService;
    /** Périodicité en jours de la maintenance préventive et de l’étalonnage (vide : non planifié). */
    private Integer frequenceMaintenance;
    private Integer frequenceEtalonnage;
    private LocalDate derniereMaintenance;
    private LocalDate dernierEtalonnage;
    /** Après une réparation, une remise en service ou un étalonnage, un contrôle doit être repassé avant de rendre des résultats. */
    private Instant controleExigeDepuis;
    @Column(length = 500)
    private String notes;
    @ElementCollection
    @CollectionTable(name = "appareil_laboratoire_examen", joinColumns = @JoinColumn(name = "appareil_id"))
    @OrderColumn(name = "position")
    @Column(name = "type_analyse_id", nullable = false)
    private List<Integer> typeIds = new ArrayList<>();

    public LocalDate getProchaineMaintenance() { return prochaine(derniereMaintenance, frequenceMaintenance); }

    public LocalDate getProchainEtalonnage() { return prochaine(dernierEtalonnage, frequenceEtalonnage); }

    private LocalDate prochaine(LocalDate derniere, Integer frequence) {
        if (frequence == null) return null;
        LocalDate depart = derniere != null ? derniere : miseEnService;
        return depart == null ? null : depart.plusDays(frequence);
    }
}
