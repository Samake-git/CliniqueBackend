package Gestion.Clinique.Samake.DTO;


import Gestion.Clinique.Samake.Model.FileInfo;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.Utilisateur;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReqRep {

    private int statusCode;
    private String error;
    private String message;
    private String token;
    private String refreshToken;
    private String expirationTime;
    private String nom;
    private String prenom;
    private String email;
    private String phone;
    private String adresse;
    private Long id;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String codeVerification;
    private RoleType roleType;
    private List<String> permissions;
    private List<String> modules;
    private Boolean plateforme;
    /** Vrai tant que le patient n'a pas remplacé le mot de passe provisoire remis par l'établissement. */
    private boolean changementMotDePasse;
    private Utilisateur utilisateur;
    private List<Utilisateur> utilisateursList;
    private FileInfo photos;
}


