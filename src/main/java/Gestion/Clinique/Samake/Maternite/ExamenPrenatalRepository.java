package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamenPrenatalRepository extends JpaRepository<ExamenPrenatal, Long> {
    List<ExamenPrenatal> findByGrossesse_IdOrderByFaitLeAscIdAsc(Long grossesse);

    List<ExamenPrenatal> findByGrossesse_IdIn(java.util.Collection<Long> grossesses);
}
