package com.lovezs.repository;

import com.lovezs.entity.Photo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;

public interface PhotoRepository
        extends JpaRepository<Photo, Long>, JpaSpecificationExecutor<Photo> {

    List<Photo> findAllByIdIn(Collection<Long> ids);

    long countByAlbumId(Long albumId);
}
