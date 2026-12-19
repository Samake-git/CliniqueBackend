package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FicheObstetricaleRepository extends JpaRepository<FicheObstetricale, Long> {
    Optional<FicheObstetricale> findByGrossesse_Id(Long grossesse);

    @Query("select max(f.numero) from FicheObstetricale f where f.numero like :prefixe")
    String dernierNumero(@Param("prefixe") String prefixe);

    @Query("select f from FicheObstetricale f join f.grossesse g where g.patient.id = :patient order by f.creeLe desc")
    java.util.List<FicheObstetricale> dePatiente(@Param("patient") Long patient);
}
