package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Model.LotPharmacie;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Unités prélevées sur un lot pour une administration ; rendues au lot si l'administration est annulée. */
@Entity
@Table(name = "sortie_stock_soin")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SortieStockSoin extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "administration_id", nullable = false)
    private Administration administration;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lot_id", nullable = false)
    private LotPharmacie lot;
    private int quantite;

    SortieStockSoin(Administration administration, LotPharmacie lot, int quantite) {
        this.administration = administration;
        this.lot = lot;
        this.quantite = quantite;
    }
}
