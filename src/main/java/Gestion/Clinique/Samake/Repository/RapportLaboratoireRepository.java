package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.RapportLaboratoire;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RapportLaboratoireRepository extends JpaRepository<RapportLaboratoire, Long> {
    Optional<RapportLaboratoire> findByAnalyseIdAndRevision(int analyseId, int revision);
    java.util.List<RapportLaboratoire> findTop100ByPatientIdOrderByPublieLeDesc(Long patientId);
}
