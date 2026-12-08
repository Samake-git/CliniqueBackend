package Gestion.Clinique.Samake.Soins;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface LigneTraitementRepository extends JpaRepository<LigneTraitement, Long> {
    @Query("select l from LigneTraitement l left join fetch l.medicament where l.sejour.id = :sejour order by l.creeLe asc, l.id asc")
    List<LigneTraitement> duSejour(@Param("sejour") Long sejour);

    @Query("select l from LigneTraitement l left join fetch l.medicament where l.sejour.id in :sejours order by l.creeLe asc, l.id asc")
    List<LigneTraitement> desSejours(@Param("sejours") Collection<Long> sejours);
}
