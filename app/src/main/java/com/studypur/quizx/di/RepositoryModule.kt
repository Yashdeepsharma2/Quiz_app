package com.studypur.quizx.di

import com.studypur.quizx.data.announcements.AnnouncementRepository
import com.studypur.quizx.data.announcements.AnnouncementRepositoryImpl
import com.studypur.quizx.data.banners.HomepageBannerRepository
import com.studypur.quizx.data.banners.HomepageBannerRepositoryImpl
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.batch.BatchRepositoryImpl
import com.studypur.quizx.data.battle.BattleRepository
import com.studypur.quizx.data.battle.BattleRepositoryImpl
import com.studypur.quizx.data.bookmarks.BookmarkRepository
import com.studypur.quizx.data.bookmarks.BookmarkRepositoryImpl
import com.studypur.quizx.data.content.ContentRepository
import com.studypur.quizx.data.content.ContentRepositoryImpl
import com.studypur.quizx.data.coupons.CouponRepository
import com.studypur.quizx.data.coupons.CouponRepositoryImpl
import com.studypur.quizx.data.creatorrequests.CreatorRequestRepository
import com.studypur.quizx.data.creatorrequests.CreatorRequestRepositoryImpl
import com.studypur.quizx.data.earnings.EarningsRepository
import com.studypur.quizx.data.earnings.EarningsRepositoryImpl
import com.studypur.quizx.data.finance.FinanceRepository
import com.studypur.quizx.data.finance.FinanceRepositoryImpl
import com.studypur.quizx.data.curriculum.ChapterRepository
import com.studypur.quizx.data.curriculum.ChapterRepositoryImpl
import com.studypur.quizx.data.curriculum.SubjectRepository
import com.studypur.quizx.data.curriculum.SubjectRepositoryImpl
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import com.studypur.quizx.data.enrollments.EnrollmentRepositoryImpl
import com.studypur.quizx.data.gamification.GamificationRepository
import com.studypur.quizx.data.gamification.GamificationRepositoryImpl
import com.studypur.quizx.data.notifications.NotificationRepository
import com.studypur.quizx.data.notifications.NotificationRepositoryImpl; import com.studypur.quizx.data.reports.OperationsReportRepository; import com.studypur.quizx.data.reports.OperationsReportRepositoryImpl; import com.studypur.quizx.data.reports.ReportedQuestionRepository; import com.studypur.quizx.data.reports.ReportedQuestionRepositoryImpl
import com.studypur.quizx.data.reports.ReportReplyRepository
import com.studypur.quizx.data.reports.ReportReplyRepositoryImpl
import com.studypur.quizx.data.live.LiveSessionRepository
import com.studypur.quizx.data.live.LiveSessionRepositoryImpl
import com.studypur.quizx.data.team.TeamQuizRepository
import com.studypur.quizx.data.team.TeamQuizRepositoryImpl
import com.studypur.quizx.data.notes.NoteRepository
import com.studypur.quizx.data.notes.NoteRepositoryImpl
import com.studypur.quizx.data.tasks.TaskRepository
import com.studypur.quizx.data.tasks.TaskRepositoryImpl
import com.studypur.quizx.data.payments.PaymentRepository
import com.studypur.quizx.data.payments.PaymentRepositoryImpl
import com.studypur.quizx.data.subscriptions.SubscriptionRepository
import com.studypur.quizx.data.subscriptions.SubscriptionRepositoryImpl
import com.studypur.quizx.data.results.ResultRepository
import com.studypur.quizx.data.results.ResultRepositoryImpl
import com.studypur.quizx.data.discussion.DiscussionRepository
import com.studypur.quizx.data.discussion.DiscussionRepositoryImpl
import com.studypur.quizx.data.reports.ReportedCommentRepository
import com.studypur.quizx.data.reports.ReportedCommentRepositoryImpl
import com.studypur.quizx.data.test.rating.RatingRepository
import com.studypur.quizx.data.test.rating.RatingRepositoryImpl
import com.studypur.quizx.data.test.QuestionRepository
import com.studypur.quizx.data.test.QuestionRepositoryImpl
import com.studypur.quizx.data.test.TestAttemptRepository
import com.studypur.quizx.data.test.TestAttemptRepositoryImpl
import com.studypur.quizx.data.test.TestRepository
import com.studypur.quizx.data.test.TestRepositoryImpl
import com.studypur.quizx.data.series.SeriesRepository
import com.studypur.quizx.data.series.SeriesRepositoryImpl
import com.studypur.quizx.data.test.pool.TargetExamPoolRepository
import com.studypur.quizx.data.test.pool.TargetExamPoolRepositoryImpl
import com.studypur.quizx.data.user.UserRepository
import com.studypur.quizx.data.user.UserRepositoryImpl
import com.studypur.quizx.data.admin.AdminRepository
import com.studypur.quizx.data.admin.AdminRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBatchRepository(impl: BatchRepositoryImpl): BatchRepository

    @Binds
    @Singleton
    abstract fun bindUserRepository(impl: UserRepositoryImpl): UserRepository

    @Binds
    @Singleton
    abstract fun bindBattleRepository(impl: BattleRepositoryImpl): BattleRepository

    @Binds
    @Singleton
    abstract fun bindLiveSessionRepository(impl: LiveSessionRepositoryImpl): LiveSessionRepository

    @Binds
    @Singleton
    abstract fun bindBookmarkRepository(impl: BookmarkRepositoryImpl): BookmarkRepository

    @Binds
    @Singleton
    abstract fun bindNoteRepository(impl: NoteRepositoryImpl): NoteRepository

    @Binds
    abstract fun bindTaskRepository(impl: TaskRepositoryImpl): TaskRepository

    @Binds
    @Singleton
    abstract fun bindTestRepository(impl: TestRepositoryImpl): TestRepository

    @Binds
    @Singleton
    abstract fun bindEnrollmentRepository(impl: EnrollmentRepositoryImpl): EnrollmentRepository

    @Binds
    @Singleton
    abstract fun bindResultRepository(impl: ResultRepositoryImpl): ResultRepository

    @Binds
    @Singleton
    abstract fun bindQuestionRepository(impl: QuestionRepositoryImpl): QuestionRepository

    @Binds
    @Singleton
    abstract fun bindTestAttemptRepository(impl: TestAttemptRepositoryImpl): TestAttemptRepository

    @Binds
    @Singleton
    abstract fun bindSeriesRepository(impl: SeriesRepositoryImpl): SeriesRepository

    @Binds
    @Singleton
    abstract fun bindContentRepository(impl: ContentRepositoryImpl): ContentRepository

    @Binds
    @Singleton
    abstract fun bindSubjectRepository(impl: SubjectRepositoryImpl): SubjectRepository

    @Binds
    @Singleton
    abstract fun bindChapterRepository(impl: ChapterRepositoryImpl): ChapterRepository

    @Binds
    @Singleton
    abstract fun bindNotificationRepository(impl: NotificationRepositoryImpl): NotificationRepository

    @Binds
    @Singleton
    abstract fun bindGamificationRepository(impl: GamificationRepositoryImpl): GamificationRepository

    @Binds
    @Singleton
    abstract fun bindReportedQuestionRepository(impl: ReportedQuestionRepositoryImpl): ReportedQuestionRepository

    @Binds
    @Singleton
    abstract fun bindReportReplyRepository(impl: ReportReplyRepositoryImpl): ReportReplyRepository

    @Binds
    @Singleton
    abstract fun bindAnnouncementRepository(impl: AnnouncementRepositoryImpl): AnnouncementRepository

    @Binds
    @Singleton
    abstract fun bindEarningsRepository(impl: EarningsRepositoryImpl): EarningsRepository

    @Binds
    @Singleton
    abstract fun bindFinanceRepository(impl: FinanceRepositoryImpl): FinanceRepository

    @Binds
    @Singleton
    abstract fun bindCouponRepository(impl: CouponRepositoryImpl): CouponRepository

    @Binds
    @Singleton
    abstract fun bindCreatorRequestRepository(impl: CreatorRequestRepositoryImpl): CreatorRequestRepository

    @Binds
    @Singleton
    abstract fun bindHomepageBannerRepository(impl: HomepageBannerRepositoryImpl): HomepageBannerRepository

    @Binds
    @Singleton
    abstract fun bindOperationsReportRepository(impl: OperationsReportRepositoryImpl): OperationsReportRepository

    @Binds
    @Singleton
    abstract fun bindTeamQuizRepository(impl: TeamQuizRepositoryImpl): TeamQuizRepository

    @Binds
    @Singleton
    abstract fun bindPaymentRepository(impl: PaymentRepositoryImpl): PaymentRepository

    @Binds
    @Singleton
    abstract fun bindSubscriptionRepository(impl: SubscriptionRepositoryImpl): SubscriptionRepository

    @Binds
    @Singleton
    abstract fun bindDiscussionRepository(impl: DiscussionRepositoryImpl): DiscussionRepository

    @Binds
    @Singleton
    abstract fun bindReportedCommentRepository(impl: ReportedCommentRepositoryImpl): ReportedCommentRepository

    @Binds
    @Singleton
    abstract fun bindRatingRepository(impl: RatingRepositoryImpl): RatingRepository

    @Binds
    @Singleton
    abstract fun bindTargetExamPoolRepository(impl: TargetExamPoolRepositoryImpl): TargetExamPoolRepository

    @Binds
    @Singleton
    abstract fun bindAdminRepository(impl: AdminRepositoryImpl): AdminRepository
}
