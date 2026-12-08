package Gestion.Clinique.Samake.QualiteLabo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InterventionAppareilRepository extends JpaRepository<InterventionAppareil, Long> {
    List<InterventionAppareil> findTop50ByAppareil_IdOrderByEffectueLeDescIdDesc(Long appareil);
}
