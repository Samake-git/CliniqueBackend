package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import org.springframework.jdbc.core.JdbcTemplate;
import lombok.AllArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@AllArgsConstructor
public class UtilisateurService implements UserDetailsService {


    private UtilisateurRepository utilisateurRepository;
    private JdbcTemplate jdbc;


    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // L'adresse e-mail ne tient pas compte des majuscules (PostgreSQL compare les textes à l'identique).
        String saisie = username == null ? "" : username.trim();
        var comptes = jdbc.queryForList("select email, tenant_id from utilisateur where lower(email) = lower(?)", saisie);
        if (comptes.isEmpty()) {
            // Patients sans e-mail : identifiant du portail (leur téléphone), même tapé avec espaces ou indicatif.
            comptes = jdbc.queryForList("select email, tenant_id from utilisateur where lower(username) = lower(?)", saisie);
            String chiffres = AccesPortailPatient.chiffres(saisie);
            if (comptes.isEmpty() && chiffres.length() >= 6 && !chiffres.equals(saisie)) {
                comptes = jdbc.queryForList("select email, tenant_id from utilisateur where lower(username) = ?", chiffres);
            }
        }
        if (comptes.size() != 1 || comptes.get(0).get("tenant_id") == null) {
            throw new UsernameNotFoundException("Identifiants incorrects");
        }
        String email = (String) comptes.get(0).get("email");
        StructureContext.set(((Number) comptes.get(0).get("tenant_id")).longValue());
        return utilisateurRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Utilisateur non trouvé : " + username));
    }





}
