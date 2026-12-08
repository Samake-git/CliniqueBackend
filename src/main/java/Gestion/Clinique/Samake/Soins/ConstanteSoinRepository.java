package Gestion.Clinique.Samake.Soins;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ConstanteSoinRepository extends JpaRepository<ConstanteSoin, Long> {
    List<ConstanteSoin> findBySejour_IdOrderByPriseLeDescIdDesc(Long sejour, Pageable page);

    /** Tous les relevés d'un séjour, du plus ancien au plus récent (feuille de température). */
    List<ConstanteSoin> findBySejour_IdOrderByPriseLeAscIdAsc(Long sejour);

    /** Relevés de tous les séjours d'un patient, du plus récent au plus ancien (dossier patient). */
    List<ConstanteSoin> findBySejour_Patient_IdOrderByPriseLeDescIdDesc(Long patient, Pageable page);

    /** Dernier relevé de chaque séjour. */
    @Query("""
            select c from ConstanteSoin c where c.sejour.id in :sejours and c.priseLe =
              (select max(d.priseLe) from ConstanteSoin d where d.sejour.id = c.sejour.id)""")
    List<ConstanteSoin> derniers(@Param("sejours") Collection<Long> sejours);
}
