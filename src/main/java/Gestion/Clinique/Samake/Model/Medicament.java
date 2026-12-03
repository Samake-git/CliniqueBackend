package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;

/** Référentiel des médicaments de la structure : prix de vente et seuil d'alerte du stock. */
@Entity
@Table(indexes = @Index(name = "ix_medicament_nom", columnList = "tenant_id, nom"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Medicament extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String nom;
    @Column(length = 60)
    private String forme;
    @Column(length = 60)
    private String dosage;
    @Column(length = 120)
    private String presentation;
    private long prixVente;
    private int seuilAlerte;
    private boolean actif;
    private Instant creeLe;

    public Medicament(String nom, String forme, String dosage, String presentation, long prixVente, int seuilAlerte) {
        modifier(nom, forme, dosage, presentation, prixVente, seuilAlerte, true);
        this.creeLe = Instant.now();
    }

    public void modifier(String nom, String forme, String dosage, String presentation, long prixVente, int seuilAlerte,
                         boolean actif) {
        this.nom = nom;
        this.forme = forme;
        this.dosage = dosage;
        this.presentation = presentation;
        this.prixVente = prixVente;
        this.seuilAlerte = seuilAlerte;
        this.actif = actif;
    }
}
