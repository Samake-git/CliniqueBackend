package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.MouvementStock;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MouvementStockRepository extends JpaRepository<MouvementStock, Long> {
    @Query("select m from MouvementStock m join fetch m.lot l where (:recherche = '' or lower(l.produit) like :motif or lower(l.numeroLot) like :motif) order by m.id desc")
    Slice<MouvementStock> recents(String recherche, String motif, Pageable page);
}
