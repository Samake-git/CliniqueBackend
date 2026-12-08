package Gestion.Clinique.Samake.QualiteLabo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MaterielControleRepository extends JpaRepository<MaterielControle, Long> {
    List<MaterielControle> findAllByOrderByIdAsc();
    List<MaterielControle> findByAppareil_IdAndTypeAnalyse_IdAndActifTrue(Long appareil, int type);
}
