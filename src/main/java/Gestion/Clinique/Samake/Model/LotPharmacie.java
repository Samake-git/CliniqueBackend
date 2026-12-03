package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDate;
import java.time.Instant;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_lot_pharmacie_structure",
        columnNames = {"tenant_id", "produit", "presentation", "numero_lot"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LotPharmacie extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String produit;
    @Column(nullable = false, length = 120)
    private String presentation;
    @Column(name = "numero_lot", nullable = false, length = 60)
    private String numeroLot;
    @Column(nullable = false)
    private LocalDate peremption;
    private int quantiteInitiale;
    private int disponible;
    private Long receptionnePar;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "medicament_id")
    private Medicament medicament;
    private Instant receptionneLe;

    public LotPharmacie(String produit, String presentation, String numeroLot,
                        LocalDate peremption, int quantite, Long auteur) {
        this.produit = produit;
        this.presentation = presentation;
        this.numeroLot = numeroLot;
        this.peremption = peremption;
        this.quantiteInitiale = quantite;
        this.disponible = quantite;
        this.receptionnePar = auteur;
        this.receptionneLe = Instant.now();
    }

    public void rattacher(Medicament medicament) { this.medicament = medicament; }

    public void retirer(int quantite) { disponible -= quantite; }

    public void restaurer(int quantite) { disponible += quantite; }
}
