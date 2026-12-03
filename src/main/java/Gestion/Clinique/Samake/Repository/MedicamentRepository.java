package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Medicament;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MedicamentRepository extends JpaRepository<Medicament, Long> {
    Slice<Medicament> findByNomContainingIgnoreCaseOrderByNomAscIdAsc(String nom, Pageable page);
    Slice<Medicament> findByActifTrueAndNomContainingIgnoreCaseOrderByNomAscIdAsc(String nom, Pageable page);
    List<Medicament> findByNomIgnoreCase(String nom);
    Optional<Medicament> findFirstByNomIgnoreCaseAndActifTrue(String nom);

    /** Médicaments actifs dont le stock utilisable (lots non périmés) est au seuil d'alerte ou en dessous. */
    @Query("""
            select m from Medicament m where m.actif = true and m.seuilAlerte > 0 and
              coalesce((select sum(l.disponible) from LotPharmacie l
                        where lower(l.produit) = lower(m.nom) and l.peremption >= :jour), 0) <= m.seuilAlerte
            order by m.nom asc, m.id asc""")
    Slice<Medicament> stockBas(@Param("jour") LocalDate jour, Pageable page);

    @Query("""
            select count(m) from Medicament m where m.actif = true and m.seuilAlerte > 0 and
              coalesce((select sum(l.disponible) from LotPharmacie l
                        where lower(l.produit) = lower(m.nom) and l.peremption >= :jour), 0) <= m.seuilAlerte""")
    long compterStockBas(@Param("jour") LocalDate jour);
}
