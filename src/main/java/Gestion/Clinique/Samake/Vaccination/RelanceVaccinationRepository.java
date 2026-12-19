package Gestion.Clinique.Samake.Vaccination;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RelanceVaccinationRepository extends JpaRepository<RelanceVaccination, Long> {
    List<RelanceVaccination> findByPatientIdOrderByFaiteLeDesc(Long patientId);

    @Query("select r from RelanceVaccination r where r.patientId in :patients order by r.faiteLe desc")
    List<RelanceVaccination> pour(@Param("patients") Collection<Long> patients);
}
