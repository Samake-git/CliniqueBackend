package Gestion.Clinique.Samake.Model;

import Gestion.Clinique.Samake.SecurityConfig.Permission;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Inheritance(strategy = InheritanceType.JOINED)
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Utilisateur extends StructureEntity implements UserDetails {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "structure_id")
    @JsonIgnore
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Structure structure;
    private String nom;
    private String prenom;
    @Column(unique = true)
    private String email;
    private String phone;
    private String username;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @ToString.Exclude
    private String password;
    private String sexe;
    private  String adresse;
    /** Mot de passe remis par l’établissement : à changer à la première connexion. */
    @JsonIgnore
    private Boolean motDePasseProvisoire;

    public boolean doitChangerMotDePasse() { return Boolean.TRUE.equals(motDePasseProvisoire); }
    private String specialite;
    /** Compte fermé par la direction (départ, suspension) : plus de connexion, mais ses actes gardent son nom. */
    @Column(name = "compte_desactive")
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    private Boolean compteDesactive;
    /** Numéro d’inscription à l’Ordre (médecins, sages-femmes, pharmaciens), imprimé sur les ordonnances. */
    @Column(length = 40)
    private String numeroOrdre;
    /** Cachet personnel du prescripteur (PNG), imprimé sur ses ordonnances à la place de celui de la structure. */
    @Column(length = 255)
    @JsonIgnore
    private String cachet;
    @OneToOne
    private FileInfo photos;

    @ManyToOne
    @JoinColumn(name = "role_id")
    private RoleType roleType;

    @ManyToOne (fetch = FetchType.EAGER)
    @JoinColumn(name = "departement_id")
    private Departement departement;

    @Column(name = "permissions_personnalisees")
    @Getter(lombok.AccessLevel.NONE)
    @Setter(lombok.AccessLevel.NONE)
    private Boolean permissionsPersonnalisees;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "utilisateur_permission", joinColumns = @JoinColumn(name = "utilisateur_id"))
    @Column(name = "permission", nullable = false, length = 32)
    @Getter(lombok.AccessLevel.NONE)
    @Setter(lombok.AccessLevel.NONE)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Set<String> droitsEnregistres = new HashSet<>();

    public boolean hasPermissionsPersonnalisees() {
        return Boolean.TRUE.equals(permissionsPersonnalisees)
                && roleType != null
                && !"ADMIN".equals(roleType.getNom())
                && !"PATIENT".equals(roleType.getNom());
    }

    public void appliquerPermissions(Set<String> permissions) {
        droitsEnregistres.clear();
        permissionsPersonnalisees = permissions != null;
        if (permissions != null) {
            droitsEnregistres.addAll(permissions);
        }
    }

    public List<String> permissionsEffectives() {
        String nomRole = roleType == null ? null : roleType.getNom();
        if (nomRole == null) {
            return List.of();
        }
        if (hasPermissionsPersonnalisees()) {
            return droitsEnregistres.stream()
                    .filter(code -> Permission.fromCode(code).filter(p -> !Permission.interditPourRole(p, nomRole)).isPresent())
                    .sorted()
                    .toList();
        }
        return Permission.defaultsForRole(nomRole).stream().map(Permission::code).sorted().toList();
    }

    @JsonIgnore
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (roleType != null && roleType.getNom() != null) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + roleType.getNom()));
        }
        for (String permission : permissionsEffectives()) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return !Boolean.TRUE.equals(compteDesactive);
    }


}
