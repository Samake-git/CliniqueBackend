package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ConsultationPostnataleRepository extends JpaRepository<ConsultationPostnatale, Long> {
    List<ConsultationPostnatale> findByGrossesse_IdOrderByFaiteLeAscIdAsc(Long grossesse);
}
