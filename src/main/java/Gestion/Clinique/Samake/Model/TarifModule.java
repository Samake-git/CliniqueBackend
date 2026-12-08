package Gestion.Clinique.Samake.Model;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import lombok.Getter;
import org.hibernate.annotations.ColumnDefault;
import lombok.Setter;

@Entity
@Getter
@Setter
public class TarifModule {
    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private ModuleStructure module;

    @Column(nullable = false)
    private long montantMensuel;

    /** Prix de chaque unité consommée au-delà de la franchise (0 : pas de facturation à l'usage). */
    @ColumnDefault("0")
    @Column(nullable = false)
    private long prixUnitaire;

    /** Unités incluses chaque mois dans le forfait avant facturation à l'usage. */
    @ColumnDefault("0")
    @Column(nullable = false)
    private long franchiseMensuelle;
}
