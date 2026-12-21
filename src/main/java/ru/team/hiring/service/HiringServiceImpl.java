package ru.team.hiring.service;

import ru.team.hiring.contracts.command.*;
import ru.team.hiring.contracts.error.*;
import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public class HiringServiceImpl implements HiringService {
    private final ApplicationHistoryRepository applicationHistoryRepository;
    private final ApplicationRepository applicationRepository;
    private final CandidateRepository candidateRepository;
    private final CompanyRepository companyRepository;
    private final RelocationChecklistRepository relocationChecklistRepository;
    private final TransactionRunner transactionRunner;
    private final VacancyRepository vacancyRepository;

    public HiringServiceImpl(ApplicationHistoryRepository applicationHistoryRepository,
                             ApplicationRepository applicationRepository,
                             CandidateRepository candidateRepository,
                             CompanyRepository companyRepository,
                             RelocationChecklistRepository relocationChecklistRepository,
                             TransactionRunner transactionRunner,
                             VacancyRepository vacancyRepository) {

        this.applicationHistoryRepository = applicationHistoryRepository;
        this.applicationRepository = applicationRepository;
        this.candidateRepository = candidateRepository;
        this.companyRepository = companyRepository;
        this.relocationChecklistRepository = relocationChecklistRepository;
        this.transactionRunner = transactionRunner;
        this.vacancyRepository = vacancyRepository;
    }

    @Override
    public Vacancy createVacancy(Actor actor, CreateVacancyCommand command) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            if (command == null) throw new InvalidInputException("Request body is required");
            if (actor.role() != Role.COMPANY) {
                throw new AccessDeniedException("Only company can create vacancies");
            }
            if (command.title() == null || command.title().isBlank()) {
                throw new InvalidInputException("Title is required");
            }
            if (command.specialization() == null || command.specialization().isBlank()) {
                throw new InvalidInputException("Specialization is required");
            }
            if (command.minExperienceYears() < 0) {
                throw new InvalidInputException("Minimum experience cannot be negative");
            }
            if (command.salaryBudgetMax() == null || command.salaryBudgetMax().compareTo(BigDecimal.ZERO) <= 0) {
                throw new InvalidInputException("Salary budget must be positive");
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
        });
    }

    @Override
    public List<Vacancy> listVacancies(Actor actor) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            if (actor.role() == Role.RECRUITER) {
                return vacancyRepository.findAll();

            } else if (actor.role() == Role.COMPANY) {
                return vacancyRepository.findByCompanyId(actor.companyId());
            }
            return List.of();
        });
    }

    @Override
    public Vacancy getVacancy(Actor actor, String vacancyId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(vacancyId, "Vacancy ID");
            Optional<Vacancy> vacancyOptional = vacancyRepository.findById(vacancyId);
            if (vacancyOptional.isEmpty()) {
                throw new NotFoundException("Vacancy not found");
            }
            Vacancy vacancy = vacancyOptional.get();
            if (actor.role() == Role.COMPANY &&
                    !vacancy.companyId().equals(actor.companyId())) {
                throw new AccessDeniedException("You do not have permission to access this vacancy");
            }
            return vacancy;
        });
    }

    @Override
    public Candidate createCandidate(Actor actor, CreateCandidateCommand command) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            if (command == null) throw new InvalidInputException("Request body is required");
            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can create candidates");
            }
            if (command.name() == null || command.name().isBlank()) {
                throw new InvalidInputException("Name is required");
            }
            if (command.specialization() == null || command.specialization().isBlank()) {
                throw new InvalidInputException("Specialization is required");
            }
            if (command.experienceYears() < 0) {
                throw new InvalidInputException("Experience cannot be negative");
            }
            if (command.salaryExpectation() == null || command.salaryExpectation().compareTo(BigDecimal.ZERO) <= 0) {
                throw new InvalidInputException("Salary must be positive");
            }

            Candidate candidate = new Candidate(
                    null,
                    command.name(),
                    command.specialization(),
                    command.experienceYears(),
                    command.salaryExpectation()
            );

            return candidateRepository.save(candidate);
        });
    }

    @Override
    public Candidate getCandidate(Actor actor, String candidateId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(candidateId, "Candidate ID");

            Optional<Candidate> candidateOptional =
                    candidateRepository.findById(candidateId);

            if (candidateOptional.isEmpty()) {
                throw new NotFoundException("Candidate not found");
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
            throw new AccessDeniedException("You do not have permission to access this candidate"
            );
        });
    }

    @Override
    public List<CandidateMatch> getMatches(Actor actor, String vacancyId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(vacancyId, "Vacancy ID");

            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can get matches");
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

            return List.copyOf(candidateMatchList);
        });
    }

    @Override
    public Application proposeCandidate(Actor actor, ProposeCandidateCommand command) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            if (command == null) throw new InvalidInputException("Request body is required");
            requireText(command.vacancyId(), "Vacancy ID");
            requireText(command.candidateId(), "Candidate ID");

            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can propose Candidate");
            }

            Vacancy vacancy = getVacancy(actor, command.vacancyId());

            if (vacancy.status() != VacancyStatus.OPEN) {
                throw new ConflictException("Vacancy is not open");
            }

            getCandidate(actor, command.candidateId());

            if (applicationRepository.findByVacancyIdAndCandidateId(
                    command.vacancyId(), command.candidateId()).isPresent()) {
                throw new ConflictException("Candidate already proposed");
            }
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
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(vacancyId, "Vacancy ID");

            getVacancy(actor, vacancyId);

            List<Application> applicationList =
                    applicationRepository.findByVacancyId(vacancyId);

            List<ApplicationView> result = new ArrayList<>();

            for (Application application : applicationList) {
                Candidate candidate = getCandidate(actor, application.candidateId());

                result.add(new ApplicationView(application, candidate));
            }

            return List.copyOf(result);
        });
    }

    @Override
    public Application decideApplication(Actor actor, String applicationId, DecideApplicationCommand command) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            if (command == null) throw new InvalidInputException("Request body is required");
            requireText(applicationId, "Application ID");
            if (actor.role() != Role.COMPANY) {
                throw new AccessDeniedException("Only company can decide application");
            }

            Application application = applicationRepository.findById(applicationId)
                    .orElseThrow(() -> new NotFoundException("Application not found"));

            Vacancy vacancy = getVacancy(actor, application.vacancyId());

            if (vacancy.status() != VacancyStatus.OPEN) {
                throw new ConflictException("Vacancy is closed");
            }

            if (application.status() != ApplicationStatus.PROPOSED) {
                throw new ConflictException("Application is not proposed");
            }

            if (command.decision() == null) throw new InvalidInputException("Decision is required");
            ApplicationStatus newStatus;
            final String reason;

            if (command.decision() == Decision.ACCEPT) {
                newStatus = ApplicationStatus.ACCEPTED;
                reason = null;
            } else {
                if (command.reason() == null || command.reason().isBlank()) {
                    throw new InvalidInputException("Rejection reason is required");
                }

                newStatus = ApplicationStatus.REJECTED;
                reason = command.reason();
            }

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
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(applicationId, "Application ID");

            if (actor.role() != Role.COMPANY) {
                throw new AccessDeniedException("Only company can confirm offer");
            }

            Application application = applicationRepository.findById(applicationId)
                    .orElseThrow(() -> new NotFoundException("Application not found"));

            Vacancy vacancy = getVacancy(actor, application.vacancyId());

            if (vacancy.status() != VacancyStatus.OPEN) {
                throw new ConflictException("Vacancy is closed");
            }

            if (application.status() != ApplicationStatus.ACCEPTED) {
                throw new ConflictException("Application is not accepted");
            }

            if (relocationChecklistRepository.existsByApplicationId(applicationId)) {
                throw new ConflictException("Checklist already exists");
            }

            Application updatedApplication = new Application(
                    application.id(),
                    application.vacancyId(),
                    application.candidateId(),
                    ApplicationStatus.OFFER_CONFIRMED
            );

            Application savedApplication = applicationRepository.save(updatedApplication);

            applicationHistoryRepository.save(new ApplicationHistoryEntry(
                    null,
                    savedApplication.id(),
                    application.status(),
                    ApplicationStatus.OFFER_CONFIRMED,
                    Role.COMPANY,
                    Instant.now(),
                    null
            ));
            List<String> itemNames = List.of(
                    "разрешение на работу",
                    "виза",
                    "жильё",
                    "первичное обустройство"
            );

            for (String itemName : itemNames) {
                relocationChecklistRepository.save(new RelocationChecklistItem(
                        null,
                        savedApplication.id(),
                        itemName,
                        false
                ));
            }

            return savedApplication;
        });
    }

    @Override
    public List<RelocationChecklistItem> getChecklist(Actor actor, String applicationId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(applicationId, "Application ID");
            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can view checklist");
            }

            Optional<Application> applicationOptional =
                    applicationRepository.findById(applicationId);

            if (applicationOptional.isEmpty()) {
                throw new NotFoundException("Application not found");
            }

            return relocationChecklistRepository.findByApplicationId(applicationId);
        });
    }

    @Override
    public RelocationChecklistItem updateChecklistItem(Actor actor, String applicationId, String itemId, MarkChecklistItemCommand command) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            if (command == null) throw new InvalidInputException("Request body is required");
            requireText(applicationId, "Application ID");
            requireText(itemId, "Checklist item ID");
            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can update checklist");
            }

            Optional<Application> applicationOptional =
                    applicationRepository.findById(applicationId);

            if (applicationOptional.isEmpty()) {
                throw new NotFoundException("Application not found");
            }

            RelocationChecklistItem item = relocationChecklistRepository.findById(itemId)
                    .orElseThrow(() -> new NotFoundException("Checklist item not found"));

            if (!item.applicationId().equals(applicationId)) {
                throw new AccessDeniedException("Checklist item does not belong to this application"
                );
            }

            RelocationChecklistItem updatedItem = new RelocationChecklistItem(
                    item.id(),
                    item.applicationId(),
                    item.itemName(),
                    command.completed()
            );

            return relocationChecklistRepository.save(updatedItem);
        });
    }

    @Override
    public Application markStarted(Actor actor, String applicationId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(applicationId, "Application ID");
            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can mark candidate as started");
            }

            Optional<Application> applicationOptional =
                    applicationRepository.findById(applicationId);

            if (applicationOptional.isEmpty()) {
                throw new NotFoundException("Application not found");
            }

            Application application = applicationOptional.get();

            Optional<Vacancy> vacancyOptional =
                    vacancyRepository.findById(application.vacancyId());

            if (vacancyOptional.isEmpty()) {
                throw new NotFoundException("Vacancy not found");
            }

            Vacancy vacancy = vacancyOptional.get();

            if (vacancy.status() != VacancyStatus.OPEN) {
                throw new ConflictException("Cannot change application after vacancy is closed");
            }

            if (application.status() != ApplicationStatus.OFFER_CONFIRMED) {
                throw new ConflictException("Application must have OFFER_CONFIRMED status"
                );
            }

            Application updatedApplication = new Application(
                    application.id(),
                    application.vacancyId(),
                    application.candidateId(),
                    ApplicationStatus.STARTED
            );

            Application savedApplication =
                    applicationRepository.save(updatedApplication);

            ApplicationHistoryEntry historyEntry = new ApplicationHistoryEntry(
                    null,
                    savedApplication.id(),
                    application.status(),
                    ApplicationStatus.STARTED,
                    Role.RECRUITER,
                    Instant.now(),
                    null
            );

            applicationHistoryRepository.save(historyEntry);

            return savedApplication;
        });
    }

    @Override
    public Vacancy closeVacancy(Actor actor, String vacancyId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(vacancyId, "Vacancy ID");
            if (actor.role() != Role.RECRUITER) {
                throw new AccessDeniedException("Only recruiter can close vacancy");
            }

            Optional<Vacancy> vacancyOptional =
                    vacancyRepository.findById(vacancyId);

            if (vacancyOptional.isEmpty()) {
                throw new NotFoundException("Vacancy not found");
            }

            Vacancy vacancy = vacancyOptional.get();

            if (vacancy.status() != VacancyStatus.OPEN) {
                throw new ConflictException("Vacancy is already closed");
            }

            List<Application> applications =
                    applicationRepository.findByVacancyId(vacancyId);

            boolean hasStartedCandidate = applications.stream()
                    .anyMatch(application ->
                            application.status() == ApplicationStatus.STARTED
                    );

            if (!hasStartedCandidate) {
                throw new ConflictException("Cannot close vacancy: no candidate has started working"
                );
            }

            Vacancy closedVacancy = new Vacancy(
                    vacancy.id(),
                    vacancy.companyId(),
                    vacancy.title(),
                    vacancy.specialization(),
                    vacancy.minExperienceYears(),
                    vacancy.salaryBudgetMax(),
                    VacancyStatus.CLOSED
            );

            return vacancyRepository.save(closedVacancy);
        });
    }

    @Override
    public List<ApplicationHistoryEntry> getApplicationHistory(Actor actor, String applicationId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(applicationId, "Application ID");
            Optional<Application> applicationOptional =
                    applicationRepository.findById(applicationId);

            if (applicationOptional.isEmpty()) {
                throw new NotFoundException("Application not found");
            }

            Application application = applicationOptional.get();

            if (actor.role() == Role.COMPANY) {
                Optional<Vacancy> vacancyOptional =
                        vacancyRepository.findById(application.vacancyId());

                if (vacancyOptional.isEmpty()) {
                    throw new NotFoundException("Vacancy not found");
                }

                Vacancy vacancy = vacancyOptional.get();

                if (!vacancy.companyId().equals(actor.companyId())) {
                    throw new AccessDeniedException("You cannot access history of another company's application"
                    );
                }
            }

            return applicationHistoryRepository.findByApplicationId(applicationId);
        });
    }

    @Override
    public AnalyticsSummary getAnalytics(Actor actor) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            List<Vacancy> vacancies;

            if (actor.role() == Role.RECRUITER) {
                vacancies = vacancyRepository.findAll();
            } else {
                vacancies = vacancyRepository.findByCompanyId(actor.companyId());
            }

            Map<VacancyStatus, Long> vacancyStats =
                    new EnumMap<>(VacancyStatus.class);

            for (VacancyStatus status : VacancyStatus.values()) {
                vacancyStats.put(status, 0L);
            }

            Map<ApplicationStatus, Long> applicationStats =
                    new EnumMap<>(ApplicationStatus.class);

            for (ApplicationStatus status : ApplicationStatus.values()) {
                applicationStats.put(status, 0L);
            }

            for (Vacancy vacancy : vacancies) {
                vacancyStats.merge(vacancy.status(), 1L, Long::sum);

                List<Application> applications =
                        applicationRepository.findByVacancyId(vacancy.id());

                for (Application application : applications) {
                    applicationStats.merge(application.status(), 1L, Long::sum);
                }
            }
            return new AnalyticsSummary(vacancyStats, applicationStats);
        });
    }

    @Override
    public String exportApplicationsCsv(Actor actor, String vacancyId) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            requireText(vacancyId, "Vacancy ID");
            getVacancy(actor, vacancyId);
            StringBuilder csv = new StringBuilder("applicationId,vacancyId,candidateId,status\r\n");
            for (Application application : applicationRepository.findByVacancyId(vacancyId)) {
                csv.append(csvCell(application.id())).append(',')
                        .append(csvCell(application.vacancyId())).append(',')
                        .append(csvCell(application.candidateId())).append(',')
                        .append(application.status().name().toLowerCase(Locale.ROOT)).append("\r\n");
            }
            return csv.toString();
        });
    }

    @Override
    public List<VacancyApplicationCount> getApplicationCountsByVacancy(Actor actor) {
        return transactionRunner.inTransaction(() -> {
            authorize(actor);
            List<Vacancy> vacancies;

            if (actor.role() == Role.RECRUITER) {
                vacancies = vacancyRepository.findAll();
            } else {
                vacancies = vacancyRepository.findByCompanyId(actor.companyId());
            }

            List<VacancyApplicationCount> result = new ArrayList<>();

            for (Vacancy vacancy : vacancies) {
                List<Application> applications =
                        applicationRepository.findByVacancyId(vacancy.id());

                result.add(new VacancyApplicationCount(
                        vacancy.id(),
                        applications.size()
                ));
            }

            return List.copyOf(result);
        });
    }

    private void authorize(Actor actor) {
        if (actor == null || actor.role() == null) throw new InvalidInputException("Role is required");
        if (actor.role() == Role.COMPANY) {
            requireText(actor.companyId(), "Company ID");
            if (companyRepository.findById(actor.companyId()).isEmpty()) throw new NotFoundException("Company not found");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) throw new InvalidInputException(name + " must not be blank");
    }

    private static String csvCell(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
