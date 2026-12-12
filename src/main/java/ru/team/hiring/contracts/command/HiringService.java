package ru.team.hiring.contracts.command;

import ru.team.hiring.contracts.model.*;
import java.util.List;

/** Application/business boundary called by the HTTP adapter. */
public interface HiringService {
    Vacancy createVacancy(Actor actor, CreateVacancyCommand command);
    List<Vacancy> listVacancies(Actor actor);
    Vacancy getVacancy(Actor actor, String vacancyId);
    Candidate createCandidate(Actor actor, CreateCandidateCommand command);
    Candidate getCandidate(Actor actor, String candidateId);
    List<CandidateMatch> getMatches(Actor actor, String vacancyId);
    Application proposeCandidate(Actor actor, ProposeCandidateCommand command);
    List<ApplicationView> listApplicationsForVacancy(Actor actor, String vacancyId);
    Application decideApplication(Actor actor, String applicationId, DecideApplicationCommand command);
    Application confirmOffer(Actor actor, String applicationId);
    List<RelocationChecklistItem> getChecklist(Actor actor, String applicationId);
    RelocationChecklistItem updateChecklistItem(Actor actor, String applicationId,
                                               String itemId, MarkChecklistItemCommand command);
    Application markStarted(Actor actor, String applicationId);
    Vacancy closeVacancy(Actor actor, String vacancyId);
    List<ApplicationHistoryEntry> getApplicationHistory(Actor actor, String applicationId);
    AnalyticsSummary getAnalytics(Actor actor);
    /** Optional requirement. Implement after required operations; null-free UTF-8 CSV text. */
    String exportApplicationsCsv(Actor actor, String vacancyId);
    /** Optional requirement. */
    List<VacancyApplicationCount> getApplicationCountsByVacancy(Actor actor);
}
