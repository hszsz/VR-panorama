package com.vrpano.service;

import com.vrpano.model.Project;
import com.vrpano.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ProjectService {
    
    private final ProjectRepository projectRepository;
    
    public Page<Project> getPublishedProjects(int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createTime"));
        return projectRepository.findByPublishedTrueOrderByCreateTimeDesc(pageRequest);
    }
    
    public List<Project> getProjectsByCategory(String category) {
        return projectRepository.findByCategoryAndPublishedTrue(category);
    }
    
    public Optional<Project> getProjectById(Long id) {
        return projectRepository.findByIdAndPublishedTrue(id);
    }
    
    public Page<Project> searchProjects(String keyword, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createTime"));
        return projectRepository.findByTitleContainingIgnoreCaseAndPublishedTrue(keyword, pageRequest);
    }
    
    @Transactional
    public Project saveProject(Project project) {
        return projectRepository.save(project);
    }
    
    @Transactional
    public void incrementViewCount(Long id) {
        projectRepository.findById(id).ifPresent(project -> {
            project.setViewCount(project.getViewCount() + 1);
            projectRepository.save(project);
        });
    }
}
