package Gestion.Clinique.Samake.Vaccination;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface DoseVaccinRepository extends JpaRepository<DoseVaccin, Long> {
    List<DoseVaccin> findByPatientIdOrderByAdministreLeAscIdAsc(Long patientId);

    @Query("select d from DoseVaccin d where d.annuleLe is null and d.patientId in :patients")
    List<DoseVaccin> validesPour(@Param("patients") Collection<Long> patients);

    @Query("select d from DoseVaccin d where d.annuleLe is null and d.externe = false and d.administreLe between :du and :au")
    List<DoseVaccin> administrees(@Param("du") LocalDate du, @Param("au") LocalDate au);
}
