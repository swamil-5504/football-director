package director.app.model;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public final class Repositories {
    private Repositories() {}

    public interface Careers extends JpaRepository<Career, Long> {
        List<Career> findAllByOrderByPlayedAtDesc();

        /** Serialises everything that moves one career's world forward. */
        @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select c from Career c where c.id = :id") Optional<Career> lock(Long id);
    }

    public interface Clubs extends JpaRepository<Club, Long> {}

    public interface Competitions extends JpaRepository<Competition, Integer> { Optional<Competition> findByCode(String code); }

    public interface Seasons extends JpaRepository<CompetitionSeason, Long> {
        List<CompetitionSeason> findByCareerIdAndSeasonYearOrderByCompetitionId(Long careerId, int year);

        List<CompetitionSeason> findByCareerIdAndCompetitionIdOrderBySeasonYearDesc(Long careerId, Integer competitionId);

        @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select s from CompetitionSeason s where s.id = :id") Optional<CompetitionSeason> lock(Long id);
    }

    public interface Tactics extends JpaRepository<UserTactic, Long> {
        List<UserTactic> findByCareerIdOrderById(Long careerId);

        Optional<UserTactic> findByCareerIdAndActiveTrue(Long careerId);
    }

    public interface Adjustments extends JpaRepository<PointsAdjustment, Long> { List<PointsAdjustment> findBySeasonIdOrderById(Long seasonId); }

    public interface NewsItems extends JpaRepository<News, Long> { List<News> findByCareerIdOrderByIdDesc(Long careerId, Limit limit); }
}
