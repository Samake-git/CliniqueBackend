package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.LotPharmacie;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

public interface LotPharmacieRepository extends JpaRepository<LotPharmacie, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LotPharmacie> findForUpdateById(Long id);

    boolean existsByProduitIgnoreCase(String produit);

    Slice<LotPharmacie> findByProduitContainingIgnoreCaseOrderByPeremptionAscIdAsc(String produit, Pageable page);
    Slice<LotPharmacie> findByProduitIgnoreCaseAndDisponibleGreaterThanAndPeremptionGreaterThanEqualOrderByPeremptionAscIdAsc(
            String produit, int disponible, LocalDate aujourdhui, Pageable page);

    /** Lots encore en stock qui arrivent à péremption entre les deux dates (bornes incluses). */
    Slice<LotPharmacie> findByDisponibleGreaterThanAndPeremptionBetweenOrderByPeremptionAscIdAsc(
            int disponible, LocalDate debut, LocalDate fin, Pageable page);
    long countByDisponibleGreaterThanAndPeremptionBetween(int disponible, LocalDate debut, LocalDate fin);

    /** Lots périmés qui contiennent encore des unités à retirer du stock. */
    Slice<LotPharmacie> findByDisponibleGreaterThanAndPeremptionLessThanOrderByPeremptionAscIdAsc(
            int disponible, LocalDate jour, Pageable page);
    long countByDisponibleGreaterThanAndPeremptionLessThan(int disponible, LocalDate jour);

    /** Stock utilisable (lots non périmés) par nom de produit, en minuscules. */
    @Query("""
            select lower(l.produit), sum(l.disponible) from LotPharmacie l
            where lower(l.produit) in :noms and l.peremption >= :jour group by lower(l.produit)""")
    List<Object[]> stockUtilisable(@Param("noms") Collection<String> noms, @Param("jour") LocalDate jour);

    /** Produits en stock utilisable (non périmé), avec leur présentation la plus courante et la quantité disponible. */
    @Query("""
            select l.produit, max(l.presentation), sum(l.disponible) from LotPharmacie l
            where l.disponible > 0 and l.peremption >= :jour group by l.produit order by l.produit""")
    List<Object[]> produitsDisponibles(@Param("jour") LocalDate jour);
}
