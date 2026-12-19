package Gestion.Clinique.Samake.Vaccination;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VaccinPlanifieRepository extends JpaRepository<VaccinPlanifie, Long> {
    List<VaccinPlanifie> findAllByOrderByOrdreAscIdAsc();
}
