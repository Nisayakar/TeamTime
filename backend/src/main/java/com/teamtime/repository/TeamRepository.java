package com.teamtime.repository;

import com.teamtime.entity.Team;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.teamtime.dto.AdminTeamResponse;

import java.util.List;

public interface TeamRepository extends JpaRepository<Team, Long> {

    @Query("""
            select distinct team
            from Team team
            join TeamMember member on member.team = team
            where member.user.id = :userId
            order by team.id desc
            """)
    List<Team> findDistinctByMemberUserId(@Param("userId") Long userId);

    @Query(value = """
            select new com.teamtime.dto.AdminTeamResponse(
                team.id,
                team.name,
                team.createdDate,
                owner.id,
                concat(coalesce(owner.name, ''), ' ', coalesce(owner.surname, '')),
                owner.username,
                (select count(m) from TeamMember m where m.team = team),
                (select count(p) from Project p where p.team = team)
            )
            from Team team
            left join TeamMember ownerMembership on ownerMembership.team = team and ownerMembership.role = 'OWNER'
            left join ownerMembership.user owner
            """,
            countQuery = "select count(team) from Team team")
    Page<AdminTeamResponse> findAdminOverview(Pageable pageable);
}
