package com.skyNet.service;

import com.skyNet.dto.OccurrenceDTO;
import com.skyNet.model.Occurrence;
import com.skyNet.model.User;
import com.skyNet.repository.OccurrenceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@Service
public class OccurrenceService {

    private final OccurrenceRepository occurrenceRepository;
    public OccurrenceService(OccurrenceRepository occurrenceRepository) {
        this.occurrenceRepository = occurrenceRepository;
    }

    public List<OccurrenceDTO> findAll() {
        return occurrenceRepository.findAll().stream()
                .map(this::convertToDTO)
                .toList();
    }

    public OccurrenceDTO findById(Long id) {
        Occurrence occurrence = occurrenceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Occurrence not found"));
        return convertToDTO(occurrence);
    }

    public OccurrenceDTO create(OccurrenceDTO dto, User user) {
        Occurrence occurrence = new Occurrence();
        applyDetails(occurrence, dto);
        occurrence.setUser(user);
        occurrence = occurrenceRepository.save(occurrence);
        return convertToDTO(occurrence);
    }

    public OccurrenceDTO update(Long id, OccurrenceDTO dto, User user) {
        Occurrence existing = findOwnedOccurrence(id, user);
        applyDetails(existing, dto);
        Occurrence updated = occurrenceRepository.save(existing);
        return convertToDTO(updated);
    }

    public List<OccurrenceDTO> findByPeriod(LocalDate dataInicial, LocalDate dataFinal) {
        return occurrenceRepository.buscarOcorrenciasPorPeriodo(dataInicial, dataFinal)
                .stream()
                .map(this::convertToDTO)
                .toList();
    }

    public List<OccurrenceDTO> findByMotivo(String motivo) {
        return occurrenceRepository.buscarOcorrenciasPorMotivo(motivo)
                .stream()
                .map(this::convertToDTO)
                .toList();
    }

    public List<OccurrenceDTO> findByMotivoParcial(String trechoMotivo) {
        return occurrenceRepository.buscarOcorrenciasPorMotivoParcial(trechoMotivo)
                .stream()
                .map(this::convertToDTO)
                .toList();
    }

    public void delete(Long id, User user) {
        occurrenceRepository.delete(findOwnedOccurrence(id, user));
    }

    private Occurrence findOwnedOccurrence(Long id, User user) {
        return occurrenceRepository.findByIdAndUser_Id(id, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private OccurrenceDTO convertToDTO(Occurrence occurrence) {
        return new OccurrenceDTO(
                occurrence.getId(),
                occurrence.getDescription(),
                occurrence.getReliable(),
                occurrence.getDate(),
                occurrence.getUser() == null ? null : occurrence.getUser().getId()
        );
    }

    private void applyDetails(Occurrence occurrence, OccurrenceDTO dto) {
        occurrence.setDescription(dto.description());
        occurrence.setReliable(dto.reliable());
        occurrence.setDate(dto.date());

    }


}
