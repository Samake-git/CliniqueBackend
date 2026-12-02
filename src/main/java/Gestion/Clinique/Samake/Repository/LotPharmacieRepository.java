package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.LotPharmacie;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

public interface LotPharmacieRepository extends JpaRepository<LotPharmacie, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LotPharmacie> findForUpdateById(Long id);

    Slice<LotPharmacie> findByProduitContainingIgnoreCaseOrderByPeremptionAscIdAsc(String produit, Pageable page);
    Slice<LotPharmacie> findByProduitIgnoreCaseAndDisponibleGreaterThanAndPeremptionGreaterThanEqualOrderByPeremptionAscIdAsc(
            String produit, int disponible, LocalDate aujourdhui, Pageable page);
}
