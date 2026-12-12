package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Réglages des dépenses de la structure (une ligne par structure). */
@Entity
@Table(name = "parametre_depense", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParametreDepense extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Jusqu'à ce montant, une petite dépense est validée d'office ; au-delà, la direction doit la valider. */
    private long seuilValidation;

    public ParametreDepense(long seuilValidation) { this.seuilValidation = seuilValidation; }

    public void fixer(long seuil) { this.seuilValidation = seuil; }
}
