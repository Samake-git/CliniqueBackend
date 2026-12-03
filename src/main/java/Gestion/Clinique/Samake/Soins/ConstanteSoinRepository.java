package Gestion.Clinique.Samake.Soins;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ConstanteSoinRepository extends JpaRepository<ConstanteSoin, Long> {
    List<ConstanteSoin> findBySejour_IdOrderByPriseLeDescIdDesc(Long sejour, Pageable page);

    /** Dernier relevé de chaque séjour. */
    @Query("""
            select c from ConstanteSoin c where c.sejour.id in :sejours and c.priseLe =
              (select max(d.priseLe) from ConstanteSoin d where d.sejour.id = c.sejour.id)""")
    List<ConstanteSoin> derniers(@Param("sejours") Collection<Long> sejours);
}
