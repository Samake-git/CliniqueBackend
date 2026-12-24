package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.EmploiDuTemps;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface EmploiDuTempsRepository extends JpaRepository<EmploiDuTemps, Long> {
    @Query("""
        select e from EmploiDuTemps e join fetch e.createur c
        where e.jour between :du and :au and (:medecinId is null or c.id = :medecinId) order by e.jour, e.heureDebut, e.id""")
    List<EmploiDuTemps> periode(LocalDate du, LocalDate au, Long medecinId);
}
