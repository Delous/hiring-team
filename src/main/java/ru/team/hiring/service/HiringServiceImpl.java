package ru.team.hiring.service;

import ru.team.hiring.contracts.command.*;
import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public class HiringServiceImpl implements HiringService {

    private final CandidateRepository candidateRepository;
    private final VacancyRepository vacancyRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationHistoryRepository applicationHistoryRepository;
    private final TransactionRunner transactionRunner;

    public HiringServiceImpl(CandidateRepository candidateRepository,
                             VacancyRepository vacancyRepository,
                             ApplicationRepository applicationRepository,
                             ApplicationHistoryRepository applicationHistoryRepository,
                             TransactionRunner transactionRunner) {
        this.candidateRepository = candidateRepository;
        this.vacancyRepository = vacancyRepository;
        this.applicationRepository = applicationRepository;
        this.applicationHistoryRepository = applicationHistoryRepository;
        this.transactionRunner = transactionRunner;

    }

    @Override
    public Vacancy createVacancy(Actor actor, CreateVacancyCommand command) {
        if (actor.role() != Role.COMPANY) {
            throw new IllegalArgumentException("Only company can create vacancies");
        }
        if (command.title() == null || command.title().isBlank()) {
            throw new IllegalArgumentException("Title is required");
        }
        if (command.specialization() == null || command.specialization().isBlank()) {
            throw new IllegalArgumentException("Specialization is required");
        }
        if (command.minExperienceYears() < 0) {
            throw new IllegalArgumentException("Minimum experience cannot be negative");
        }
        if (command.salaryBudgetMax() == null || command.salaryBudgetMax().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Salary budget must be non-negative");
        }

        Vacancy vacancy = new Vacancy(
                null,
                actor.companyId(),
                command.title(),
                command.specialization(),
                command.minExperienceYears(),
                command.salaryBudgetMax(),
                VacancyStatus.OPEN
        );
        return vacancyRepository.save(vacancy);
    }

    @Override
    public List<Vacancy> listVacancies(Actor actor) {
        if (actor.role() == Role.RECRUITER) {
            return vacancyRepository.findAll();

        } else if (actor.role() == Role.COMPANY) {
            return vacancyRepository.findByCompanyId(actor.companyId());
        }
        return List.of();
    }

    @Override
    public Vacancy getVacancy(Actor actor, String vacancyId) {
        Optional<Vacancy> vacancyOptional = vacancyRepository.findById(vacancyId);
        if (vacancyOptional.isEmpty()) {
            throw new IllegalArgumentException("Vacancy not found");
        }
        Vacancy vacancy = vacancyOptional.get();
        if (actor.role() == Role.COMPANY &&
                !vacancy.companyId().equals(actor.companyId())) {
            throw new IllegalArgumentException("You do not have permission to access this vacancy");
        }
        return vacancy;
    }

    @Override
    public Candidate createCandidate(Actor actor, CreateCandidateCommand command) {
        if (actor.role() != Role.RECRUITER) {
            throw new IllegalArgumentException("Only recruiter can create candidates"); // Поменять куда именно будет выбрасываться исключение
        }
        if (command.name() == null || command.name().isBlank()) {
            throw new IllegalArgumentException("Name is required");
        }
        if (command.specialization() == null || command.specialization().isBlank()) {
            throw new IllegalArgumentException("Specialization is required");
        }
        if (command.experienceYears() < 0) {
            throw new IllegalArgumentException("Experience cannot be negative");
        }
        if (command.salaryExpectation() == null || command.salaryExpectation().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Salary must be non-negative");
        }

        Candidate candidate = new Candidate( // Как создаеться ID
                null,
                command.name(),
                command.specialization(),
                command.experienceYears(),
                command.salaryExpectation()
        );

        return candidateRepository.save(candidate);
    }

    @Override
    public Candidate getCandidate(Actor actor, String candidateId) {

        Optional<Candidate> candidateOptional =
                candidateRepository.findById(candidateId);

        if (candidateOptional.isEmpty()) {
            throw new IllegalArgumentException("Candidat not found");
        }

        if (actor.role() == Role.RECRUITER) {
            return candidateOptional.get();
        } else if (actor.role() == Role.COMPANY) {
            List<Application> applicationList =
                    applicationRepository.findByCandidateId(candidateId);

            List<Vacancy> vacancyList = listVacancies(actor);

            for (Vacancy vacancy : vacancyList) {
                for (Application application : applicationList) {
                    if (vacancy.id().equals(application.vacancyId())) {
                        return candidateOptional.get();
                    }
                }
            }
        }
        throw new IllegalArgumentException(
                "You do not have permission to access this candidate"
        );
    }

    @Override
    public List<CandidateMatch> getMatches(Actor actor, String vacancyId) {

        if (actor.role() != Role.RECRUITER) {
            throw new IllegalArgumentException("Only recruiter can get matches");
        }
        Vacancy vacancy = getVacancy(actor, vacancyId);
        List<CandidateMatch> candidateMatchList = new ArrayList<>();
        List<Candidate> candidateList = candidateRepository.findAll();

        for (Candidate candidate : candidateList) {
            List<CriterionResult> criterionResultList = new ArrayList<>();
            int score = 0;

            String criterio_1 = String.format("Candidate specialization: %s, vacancy specialization: %s",
                    candidate.specialization(), vacancy.specialization());
            String criterio_2 = String.format("Candidate experience: %d years, required experience: %d years",
                    candidate.experienceYears(), vacancy.minExperienceYears());
            String criterio_3 = String.format("Candidate salary expectation: %s, vacancy budget: %s",
                    candidate.salaryExpectation(), vacancy.salaryBudgetMax());

            boolean specializationMatches =
                    vacancy.specialization().trim()
                            .equalsIgnoreCase(candidate.specialization().trim());

            boolean experienceYearsMatches =
                    vacancy.minExperienceYears() <= candidate.experienceYears();

            boolean salaryMatches =
                    candidate.salaryExpectation().compareTo(vacancy.salaryBudgetMax()) <= 0;

            criterionResultList.add(new CriterionResult(
                    MatchCriterion.SPECIALIZATION,
                    specializationMatches,
                    criterio_1));
            criterionResultList.add(new CriterionResult(
                    MatchCriterion.EXPERIENCE,
                    experienceYearsMatches,
                    criterio_2));
            criterionResultList.add(new CriterionResult(
                    MatchCriterion.SALARY,
                    salaryMatches,
                    criterio_3));

            if (specializationMatches) {
                score++;
            }
            if (experienceYearsMatches) {
                score++;
            }
            if (salaryMatches) {
                score++;
            }

            CandidateMatch candidateMatch = new CandidateMatch(
                    candidate,
                    score,
                    criterionResultList);

            candidateMatchList.add(candidateMatch);
        }

        candidateMatchList.sort(
                Comparator.comparingInt(CandidateMatch::score)
                        .reversed()
                        .thenComparing(match -> match.candidate().id())
        );

        return candidateMatchList;
    }

    @Override
    public Application proposeCandidate(Actor actor, ProposeCandidateCommand command) {

        if (actor.role() != Role.RECRUITER) {
            throw new IllegalArgumentException("Only recruiter can propose Candidate");
        }

        Vacancy vacancy = getVacancy(actor, command.vacancyId());

        if (vacancy.status() != VacancyStatus.OPEN) {
            throw new IllegalArgumentException("Vacancy is not open");
        }

        getCandidate(actor, command.candidateId());

        if (applicationRepository.findByVacancyIdAndCandidateId(
                command.vacancyId(), command.candidateId()).isPresent()) {
            throw new IllegalArgumentException("Candidate already proposed");
        }
        return transactionRunner.inTransaction(() -> {
            Application application = new Application(
                    null,
                    command.vacancyId(),
                    command.candidateId(),
                    ApplicationStatus.PROPOSED
            );

            Application savedApplication = applicationRepository.save(application);

            ApplicationHistoryEntry historyEntry = new ApplicationHistoryEntry(
                    null,
                    savedApplication.id(),
                    null,
                    ApplicationStatus.PROPOSED,
                    Role.RECRUITER,
                    Instant.now(),
                    null
            );

            applicationHistoryRepository.save(historyEntry);

            return savedApplication;
        });
    }

    @Override
    public List<ApplicationView> listApplicationsForVacancy(Actor actor, String vacancyId) {
        if (actor.role() != Role.COMPANY) {
            throw new IllegalArgumentException("Only company can view applications");
        }

        getVacancy(actor, vacancyId);

        List<Application> applicationList=
                applicationRepository.findByVacancyId(vacancyId);

        List<ApplicationView> result = new ArrayList<>();

        for (Application application : applicationList) {
            Candidate candidate = getCandidate(actor, application.candidateId());

            result.add(new ApplicationView(application, candidate));
        }

        return result;
    }

    @Override
    public Application decideApplication(Actor actor, String applicationId, DecideApplicationCommand command) {
        if (actor.role() != Role.COMPANY) {
            throw new IllegalArgumentException("Only company can decide application");
        }

        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Application not found"));

        Vacancy vacancy = getVacancy(actor, application.vacancyId());

        if (vacancy.status() != VacancyStatus.OPEN) {
            throw new IllegalArgumentException("Vacancy is closed");
        }

        if (application.status() != ApplicationStatus.PROPOSED) {
            throw new IllegalArgumentException("Application is not proposed");
        }

        ApplicationStatus newStatus;
        final String reason;

        if (command.decision() == Decision.ACCEPT) {
            newStatus = ApplicationStatus.ACCEPTED;
            reason = null;
        } else {
            if (command.reason() == null || command.reason().isBlank()) {
                throw new IllegalArgumentException("Rejection reason is required");
            }

            newStatus = ApplicationStatus.REJECTED;
            reason = command.reason();
        }

        return transactionRunner.inTransaction(() -> {
            Application updatedApplication = new Application(
                    application.id(),
                    application.vacancyId(),
                    application.candidateId(),
                    newStatus
            );

            Application savedApplication = applicationRepository.save(updatedApplication);

            ApplicationHistoryEntry historyEntry = new ApplicationHistoryEntry(
                    null,
                    savedApplication.id(),
                    application.status(),
                    newStatus,
                    Role.COMPANY,
                    Instant.now(),
                    reason
            );

            applicationHistoryRepository.save(historyEntry);

            return savedApplication;
        });
    }

    @Override
    public Application confirmOffer(Actor actor, String applicationId) {
        return null;
    }

    @Override
    public List<RelocationChecklistItem> getChecklist(Actor actor, String applicationId) {
        return List.of();
    }

    @Override
    public RelocationChecklistItem updateChecklistItem(Actor actor, String applicationId, String itemId, MarkChecklistItemCommand command) {
        return null;
    }

    @Override
    public Application markStarted(Actor actor, String applicationId) {
        return null;
    }

    @Override
    public Vacancy closeVacancy(Actor actor, String vacancyId) {
        return null;
    }

    @Override
    public List<ApplicationHistoryEntry> getApplicationHistory(Actor actor, String applicationId) {
        return List.of();
    }

    @Override
    public AnalyticsSummary getAnalytics(Actor actor) {
        return null;
    }

    @Override
    public String exportApplicationsCsv(Actor actor, String vacancyId) {
        return "";
    }

    @Override
    public List<VacancyApplicationCount> getApplicationCountsByVacancy(Actor actor) {
        return List.of();
    }
}