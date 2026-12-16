package Gestion.Clinique.Samake.Journal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JournalActiviteRepository extends JpaRepository<JournalActivite, Long> {
    List<JournalActivite> findTop200ByObjetAndObjetIdOrderByIdDesc(String objet, Long objetId);
    Page<JournalActivite> findAllByOrderByIdDesc(Pageable page);
    Page<JournalActivite> findByObjetOrderByIdDesc(String objet, Pageable page);
}
