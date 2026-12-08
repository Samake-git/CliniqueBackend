package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;

/** Formule de garantie d'un organisme : taux de prise en charge par type de dépense. */
@Entity
@Table(name = "convention_assurance")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Convention extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organisme_id", nullable = false)
    private Organisme organisme;
    @Column(nullable = false, length = 120)
    private String nom;
    /** Pourcentages pris en charge (0 à 100) : consultations et actes, pharmacie, hospitalisation. */
    private int tauxActes;
    private int tauxPharmacie;
    private int tauxHospitalisation;
    /** Part maximale de l'organisme par facture, ordonnance ou séjour ; vide = sans plafond. */
    private Long plafondParDocument;
    private boolean actif = true;

    public Convention(Organisme organisme) { this.organisme = organisme; }

    public void modifier(String nom, int actes, int pharmacie, int hospitalisation, Long plafond, boolean actif) {
        this.nom = nom;
        this.tauxActes = actes;
        this.tauxPharmacie = pharmacie;
        this.tauxHospitalisation = hospitalisation;
        this.plafondParDocument = plafond;
        this.actif = actif;
    }

    public int taux(PriseEnCharge.Source source) {
        return switch (source) {
            case FACTURE -> tauxActes;
            case ORDONNANCE -> tauxPharmacie;
            case SEJOUR -> tauxHospitalisation;
        };
    }
}
