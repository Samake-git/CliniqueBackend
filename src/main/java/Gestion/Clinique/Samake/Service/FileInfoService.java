package Gestion.Clinique.Samake.Service;


import Gestion.Clinique.Samake.Model.FileInfo;
import Gestion.Clinique.Samake.Repository.FileInfoRepository;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@AllArgsConstructor
@Service
public class FileInfoService {

    @Autowired
    private FileInfoRepository fileInfoRepository;


    private FilesStorageService filesStorageService;

    @Transactional(Transactional.TxType.REQUIRED)
    public FileInfo creerFileInfo(MultipartFile file) {
        String filename = filesStorageService.save(file);
        FileInfo fileInfo = new FileInfo();
        fileInfo.setName(filename);
        fileInfo.setUrl("/files/" + filename);
        return this.fileInfoRepository.save(fileInfo);
    }

}
