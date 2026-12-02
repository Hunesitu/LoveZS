package com.lovezs.repository;

import com.lovezs.entity.DiaryPhoto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DiaryPhotoRepository extends JpaRepository<DiaryPhoto, Long> {

    List<DiaryPhoto> findByDiaryIdOrderByPositionAscIdAsc(Long diaryId);

    long countByDiaryId(Long diaryId);

    Optional<DiaryPhoto> findByDiaryIdAndPhotoId(Long diaryId, Long photoId);

    boolean existsByDiaryIdAndPhotoId(Long diaryId, Long photoId);

    void deleteByDiaryId(Long diaryId);
}
