package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GrossesseAnterieureRepository extends JpaRepository<GrossesseAnterieure, Long> {
    List<GrossesseAnterieure> findByPatient_IdOrderByAnneeAscRangAscIdAsc(Long patient);
    long countByPatient_Id(Long patient);
}
