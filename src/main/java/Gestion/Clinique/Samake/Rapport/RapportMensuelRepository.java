package Gestion.Clinique.Samake.Rapport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RapportMensuelRepository extends JpaRepository<RapportMensuel, Long> {
    Optional<RapportMensuel> findByMois(String mois);
    List<RapportMensuel> findTop24ByOrderByMoisDesc();
}
