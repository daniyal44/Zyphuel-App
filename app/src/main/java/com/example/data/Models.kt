package com.example.data

import android.os.Build

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// 1. User Entity representing Customers, Riders, and Admin accounts
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val email: String,
    val name: String,
    val passwordHash: String,
    val role: String, // "customer", "rider", "admin"
    val phoneNumber: String,
    val isVerified: Boolean = false, // Riders must be approved by Admin
    val hasRequestedVerification: Boolean = false, // Rider requested verified badge application
    val vehicleType: String? = null, // "Bike", "Pickup", "Truck" (Riders only)
    val vehicleNo: String? = null,    // Riders only
    val profilePictureUri: String? = null, // Profile picture URI or Base64 (both customers & riders)
    // Pakistani Rider Legal Verification fields
    val country: String? = "Pakistan",
    val documentType: String? = null, // "CNIC" or "Passport"
    val cnicOrPassport: String? = null,
    val drivingLicense: String? = null,
    val isFaceVerified: Boolean = false,
    
    // --- ADVANCED RIDER MASTER REGISTRATION FIELDS ---
    val fathersName: String? = null,
    val dob: String? = null,
    val gender: String? = null,
    val cnicIssueDate: String? = null,
    val cnicExpiryDate: String? = null,
    val cnicFrontImage: String? = null,
    val cnicBackImage: String? = null,
    
    val residentialAddress: String? = null,
    val city: String? = null,
    val province: String? = null,
    val postalCode: String? = null,
    
    val vehicleMake: String? = null,
    val vehicleModel: String? = null,
    val vehicleColor: String? = null,
    val vehicleRegBookImage: String? = null,
    val vehiclePhoto: String? = null,
    
    val licenseCategory: String? = null,
    val licenseIssueDate: String? = null,
    val licenseExpiryDate: String? = null,
    val licenseFrontImage: String? = null,
    val licenseBackImage: String? = null,
    
    val emergencyName: String? = null,
    val emergencyRelationship: String? = null,
    val emergencyPhone: String? = null,
    
    val passportPhoto: String? = null,
    val selfieHoldingCnic: String? = null,
    val policeCertificate: String? = null,
    
    val termsAccepted: Boolean = false,
    val declarationAccepted: Boolean = false,
    val authProvider: String = "Email", // "Email", "Google", "Facebook", "GitHub"
    
    // --- SYSTEM FIELDS (HIDDEN / BACKEND) ---
    val riderNumber: Int? = null, // Sequential assigned rider number (e.g. 1, 2, 3...)
    val riderId: String? = null, // e.g. "RIDER-1"
    val cnicVerificationStatus: String = "Pending", // "Pending", "Verified", "Rejected"
    val licenseVerificationStatus: String = "Pending", // "Pending", "Verified", "Rejected"
    val adminApprovalStatus: String = "Pending", // "Pending", "Approved", "Rejected"
    val registrationStatus: String = "Pending", // "Pending", "Approved", "Rejected"
    val accountStatus: String = "Active", // "Active", "Suspended", "Blocked"
    val blockedUsers: String = "", // Comma-separated emails of blocked users
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 2. Order Entity representing premium delivery orders for Lahore
@Entity(tableName = "orders")
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val customerEmail: String,
    val customerName: String,
    val customerPhone: String,
    val serviceType: String, // "Petrol", "Diesel", "High-Octane"
    val quantity: Int, // Volume in Liters
    val totalPrice: Double,
    // Pricing snapshot - immutable, stored at order time
    val basePrice: Double = 0.0, // Verified base price at order time (before any markup)
    val markupAtOrderTime: Double = 5.0, // Rs. 5.00/L markup at order time (0.00 since website includes it)
    val finalPricePerLitre: Double = 0.0, // Final customer price per litre at order time
    val priceSource: String = "Market consensus", // e.g. "Website", "Market consensus", "Cache"
    val priceVersion: String = "v1.0", // Price version identifier for immutability

    val deliveryAddress: String,
    val paymentMethod: String = "Cash on Delivery",
    val status: String, // "Pending", "Assigned", "Delivering", "Completed", "Cancelled"
    val riderEmail: String? = null,
    val riderName: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val etaMinutes: Int = 30, // Estimated Time of Arrival
    val rating: Int? = null,
    val feedback: String? = null,
    // Geo coordinates for real-time map tracking (nullable = backward compatible)
    val destLat: Double? = null,  // Customer delivery destination latitude
    val destLng: Double? = null,  // Customer delivery destination longitude
    val originLat: Double? = null, // Depot / pickup origin latitude
    val originLng: Double? = null  // Depot / pickup origin longitude
)

// 3. Audit Log Entity for administrative action tracking
@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val action: String,
    val performedBy: String,
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

// 4. Notification Entity for in-app notifications
@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val targetRole: String, // "customer", "rider", "admin", "all"
    val isRead: Boolean = false
)

// --- DAOs (Data Access Objects) ---

@Dao
interface UserDao {
    // Case-insensitive lookup (2026-10-23): prevents duplicate signups such as
    // "Ali@x.com" vs "ali@x.com", and lets users log in with any email casing.
    @Query("SELECT * FROM users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun getUserByEmail(email: String): UserEntity?

    @Query("SELECT * FROM users WHERE role = :role")
    suspend fun getUsersByRole(role: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE role = 'rider'")
    fun getAllRidersFlow(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE role = 'rider' AND isVerified = 1")
    fun getActiveVerifiedRidersFlow(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE role = 'customer'")
    fun getAllCustomersFlow(): Flow<List<UserEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    // Registration-only insert (2026-10-23): ABORT instead of REPLACE, so a concurrent
    // or case-variant duplicate signup can never overwrite an existing account record.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewUser(user: UserEntity)

    @Update
    suspend fun updateUser(user: UserEntity)

    @Query("UPDATE users SET isVerified = :verified WHERE email = :email")
    suspend fun updateRiderVerification(email: String, verified: Boolean)

    @Query("DELETE FROM users WHERE email = :email")
    suspend fun deleteUserByEmail(email: String)
}

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    fun getAllOrdersFlow(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE LOWER(customerEmail) = LOWER(:email) ORDER BY createdAt DESC")
    fun getOrdersForCustomerFlow(email: String): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE LOWER(riderEmail) = LOWER(:email) OR (riderEmail IS NULL AND status = 'Pending') ORDER BY createdAt DESC")
    fun getOrdersForRiderFlow(email: String): Flow<List<OrderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrder(order: OrderEntity): Long

    @Update
    suspend fun updateOrder(order: OrderEntity)

    @Query("SELECT * FROM orders WHERE id = :id LIMIT 1")
    suspend fun getOrderById(id: Int): OrderEntity?

    @Query("DELETE FROM orders WHERE id = :id")
    suspend fun deleteOrderById(id: Int)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC")
    fun getAllLogsFlow(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: AuditLogEntity)
}

// 5. Marked Location Entity for permanent user-selected location pins
@Entity(tableName = "marked_locations")
data class MarkedLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userEmail: String,
    val label: String, // e.g. "Home Pin", "Work Site", "Farmhouse Pin"
    val address: String, // e.g. "House 42, Block C2, Gulberg III, Lahore"
    val latitude: Double = 31.5204,
    val longitude: Double = 74.3587,
    val isPrimary: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY timestamp DESC")
    fun getAllNotificationsFlow(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE targetRole = :role OR targetRole = 'all' ORDER BY timestamp DESC")
    fun getNotificationsForRoleFlow(role: String): Flow<List<NotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(notification: NotificationEntity)

    @Query("DELETE FROM notifications")
    suspend fun clearAllNotifications()
}

@Dao
interface MarkedLocationDao {
    @Query("SELECT * FROM marked_locations WHERE userEmail = :email ORDER BY isPrimary DESC, createdAt DESC")
    fun getMarkedLocationsForUserFlow(email: String): Flow<List<MarkedLocationEntity>>

    @Query("SELECT * FROM marked_locations WHERE userEmail = :email AND isPrimary = 1 LIMIT 1")
    suspend fun getPrimaryLocationForUser(email: String): MarkedLocationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMarkedLocation(location: MarkedLocationEntity): Long

    @Query("DELETE FROM marked_locations WHERE id = :id")
    suspend fun deleteMarkedLocation(id: Int)

    @Query("UPDATE marked_locations SET isPrimary = 0 WHERE userEmail = :email")
    suspend fun clearPrimaryLocationsForUser(email: String)

    @Query("UPDATE marked_locations SET isPrimary = 1 WHERE id = :id")
    suspend fun setPrimaryLocation(id: Int)

    @Query("DELETE FROM marked_locations WHERE userEmail = :email")
    suspend fun deleteMarkedLocationsForUser(email: String)
}


// --- App Database definition ---

@Database(entities = [UserEntity::class, OrderEntity::class, AuditLogEntity::class, NotificationEntity::class, MarkedLocationEntity::class, com.example.data.vehicle.VehicleEntity::class, UserSessionEntity::class, UserEventEntity::class, UserSatisfactionEntity::class], version = 14, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun orderDao(): OrderDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun notificationDao(): NotificationDao
    abstract fun markedLocationDao(): MarkedLocationDao
    abstract fun vehicleDao(): com.example.data.vehicle.VehicleDao
    abstract fun userSessionDao(): UserSessionDao
    abstract fun userEventDao(): UserEventDao
    abstract fun userSatisfactionDao(): UserSatisfactionDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = androidx.room.Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "zyphuel_database"
                )
                    .addMigrations(MIGRATION_12_TO_13, MIGRATION_13_TO_14)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

/**
 * Migration 12 -> 13: no schema change, added purely so existing user data
 * (users, orders, audit logs, notifications, marked locations, vehicles)
 * is preserved on app update. NEVER use fallbackToDestructiveMigration():
 * it deletes all user data whenever the database version changes.
 * Any future version bump MUST add a matching Migration here.
 * Added: 2026-10-23
 */
val MIGRATION_12_TO_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Intentional no-op: schema identical, only the version counter changes.
        // All existing rows stay untouched.
    }
}

/**
 * Migration 13 -> 14: Adds user analytics tables (user_sessions, user_events, user_satisfaction)
 * for detailed user behavior tracking in the admin dashboard.
 * Added: 2026-11-19
 */
val MIGRATION_13_TO_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Create user_sessions table
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS user_sessions (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "userEmail TEXT NOT NULL, " +
            "userName TEXT NOT NULL DEFAULT '', " +
            "role TEXT NOT NULL DEFAULT 'customer', " +
            "sessionStart INTEGER NOT NULL DEFAULT 0, " +
            "sessionEnd INTEGER, " +
            "totalDurationSeconds INTEGER NOT NULL DEFAULT 0, " +
            "timesAppOpened INTEGER NOT NULL DEFAULT 1, " +
            "totalTimeInForegroundSeconds INTEGER NOT NULL DEFAULT 0, " +
            "totalTimeInBackgroundSeconds INTEGER NOT NULL DEFAULT 0, " +
            "lastActivityAt INTEGER NOT NULL DEFAULT 0, " +
            "currentScreen TEXT NOT NULL DEFAULT '', " +
            "deviceId TEXT NOT NULL DEFAULT '', " +
            "appVersion TEXT NOT NULL DEFAULT '', " +
            "country TEXT NOT NULL DEFAULT 'Pakistan', " +
            "city TEXT NOT NULL DEFAULT '', " +
            "deviceModel TEXT NOT NULL DEFAULT '', " +
            "osVersion TEXT NOT NULL DEFAULT '', " +
            "timezone TEXT NOT NULL DEFAULT '', " +
            "userSatisfied INTEGER NOT NULL DEFAULT 0, " +
            "createdAt INTEGER NOT NULL DEFAULT 0, " +
            "updatedAt INTEGER NOT NULL DEFAULT 0" +
            ")"
        )
        // Create user_events table
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS user_events (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "userEmail TEXT NOT NULL, " +
            "userName TEXT NOT NULL DEFAULT '', " +
            "sessionId INTEGER NOT NULL DEFAULT 0, " +
            "eventType TEXT NOT NULL, " +
            "eventName TEXT NOT NULL, " +
            "eventDetails TEXT NOT NULL DEFAULT '', " +
            "screenName TEXT NOT NULL DEFAULT '', " +
            "timestamp INTEGER NOT NULL DEFAULT 0, " +
            "durationMs INTEGER NOT NULL DEFAULT 0, " +
            "deviceModel TEXT NOT NULL DEFAULT '', " +
            "appVersion TEXT NOT NULL DEFAULT ''" +
            ")"
        )
        // Create user_satisfaction table
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS user_satisfaction (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "userEmail TEXT NOT NULL, " +
            "userName TEXT NOT NULL DEFAULT '', " +
            "satisfactionScore INTEGER NOT NULL DEFAULT 0, " +
            "feedbackText TEXT NOT NULL DEFAULT '', " +
            "feedbackCategory TEXT NOT NULL DEFAULT '', " +
            "appVersion TEXT NOT NULL DEFAULT '', " +
            "timestamp INTEGER NOT NULL DEFAULT 0, " +
            "createdAt INTEGER NOT NULL DEFAULT 0" +
            ")"
        )
    }
}

// 6. User Session Entity for detailed analytics tracking
@Entity(tableName = "user_sessions")
data class UserSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userEmail: String,
    val userName: String = "",
    val role: String = "customer",
    val sessionStart: Long = System.currentTimeMillis(),
    val sessionEnd: Long? = null,
    val totalDurationSeconds: Int = 0,
    val timesAppOpened: Int = 1,
    val totalTimeInForegroundSeconds: Long = 0,
    val totalTimeInBackgroundSeconds: Long = 0,
    val lastActivityAt: Long = System.currentTimeMillis(),
    val currentScreen: String = "",
    val deviceId: String = "",
    val appVersion: String = "",
    val country: String = "Pakistan",
    val city: String = "",
    val deviceModel: String = Build.MODEL,
    val osVersion: String = Build.VERSION.SDK_INT.toString(),
    val timezone: String = java.util.TimeZone.getDefault().getID(),
    val userSatisfied: Boolean = false, // Post-delivery satisfaction flag
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 7. User Event Entity for granular user interaction tracking
@Entity(tableName = "user_events")
data class UserEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userEmail: String,
    val userName: String = "",
    val sessionId: Int = 0,
    val eventType: String, // "APP_OPEN", "APP_CLOSE", "BUTTON_CLICK", "SERVICE_USED", "SCREEN_VIEW", "ORDER_PLACED", "SESSION_START", "SESSION_END"
    val eventName: String, // e.g., "order_now_button", "fuel_price_screen", "petrol_service"
    val eventDetails: String = "", // JSON string with extra details
    val screenName: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val durationMs: Long = 0, // How long on screen before event
    val deviceModel: String = Build.MODEL,
    val appVersion: String = ""
)

// 8. User Satisfaction Entity for tracking user satisfaction with the app
@Entity(tableName = "user_satisfaction")
data class UserSatisfactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userEmail: String,
    val userName: String = "",
    val satisfactionScore: Int = 0, // 1-5 scale (1=Very Dissatisfied, 5=Very Satisfied)
    val feedbackText: String = "",
    val feedbackCategory: String = "", // "UI/UX", "Performance", "Pricing", "Delivery", "Customer Service", "Other"
    val appVersion: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)

// --- User Analytics DAOs ---

@Dao
interface UserSessionDao {
    @Query("SELECT * FROM user_sessions ORDER BY sessionStart DESC")
    fun getAllSessionsFlow(): Flow<List<UserSessionEntity>>

    @Query("SELECT * FROM user_sessions WHERE userEmail = :email ORDER BY sessionStart DESC")
    fun getSessionsForUserFlow(email: String): Flow<List<UserSessionEntity>>

    @Query("SELECT * FROM user_sessions WHERE userEmail = :email AND sessionEnd IS NULL ORDER BY sessionStart DESC LIMIT 1")
    suspend fun getActiveSession(email: String): UserSessionEntity?

    @Query("SELECT COUNT(*) FROM user_sessions WHERE userEmail = :email")
    suspend fun getSessionCountForUser(email: String): Int

    @Query("SELECT SUM(totalDurationSeconds) FROM user_sessions WHERE userEmail = :email")
    suspend fun getTotalUsageSecondsForUser(email: String): Int?

    @Query("SELECT AVG(totalDurationSeconds) FROM user_sessions WHERE userEmail = :email")
    suspend fun getAverageSessionDurationForUser(email: String): Double?

    @Query("SELECT * FROM user_sessions WHERE sessionStart >= :startTime AND sessionStart <= :endTime ORDER BY sessionStart DESC")
    fun getSessionsInRangeFlow(startTime: Long, endTime: Long): Flow<List<UserSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: UserSessionEntity): Long

    @Update
    suspend fun updateSession(session: UserSessionEntity)

    @Query("UPDATE user_sessions SET sessionEnd = :end, totalDurationSeconds = :duration, updatedAt = :now WHERE id = :id")
    suspend fun endSession(id: Int, end: Long, duration: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE user_sessions SET userSatisfied = :satisfied, updatedAt = :now WHERE id = :id")
    suspend fun updateSatisfaction(id: Int, satisfied: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM user_sessions WHERE userEmail = :email")
    suspend fun deleteSessionsForUser(email: String)
}

@Dao
interface UserEventDao {
    @Query("SELECT * FROM user_events ORDER BY timestamp DESC")
    fun getAllEventsFlow(): Flow<List<UserEventEntity>>

    @Query("SELECT * FROM user_events WHERE userEmail = :email ORDER BY timestamp DESC")
    fun getEventsForUserFlow(email: String): Flow<List<UserEventEntity>>

    @Query("SELECT * FROM user_events WHERE eventType = :type ORDER BY timestamp DESC")
    fun getEventsByTypeFlow(type: String): Flow<List<UserEventEntity>>

    @Query("SELECT eventName, COUNT(*) as count FROM user_events WHERE eventType = 'BUTTON_CLICK' GROUP BY eventName ORDER BY count DESC")
    suspend fun getMostClickedButtons(): List<ButtonClickCount>

    @Query("SELECT eventName, COUNT(*) as count FROM user_events WHERE eventType = 'SERVICE_USED' GROUP BY eventName ORDER BY count DESC")
    suspend fun getMostUsedServices(): List<ServiceUsageCount>

    @Query("SELECT COUNT(*) FROM user_events WHERE userEmail = :email AND eventType = 'APP_OPEN'")
    suspend fun getAppOpenCountForUser(email: String): Int

    @Query("SELECT COUNT(*) FROM user_events WHERE eventType = 'APP_OPEN'")
    suspend fun getTotalAppOpens(): Int

    @Query("SELECT * FROM user_events WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC")
    fun getEventsInRangeFlow(startTime: Long, endTime: Long): Flow<List<UserEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: UserEventEntity): Long

    @Query("DELETE FROM user_events WHERE userEmail = :email")
    suspend fun deleteEventsForUser(email: String)
}

@Dao
interface UserSatisfactionDao {
    @Query("SELECT * FROM user_satisfaction ORDER BY timestamp DESC")
    fun getAllSatisfactionFlow(): Flow<List<UserSatisfactionEntity>>

    @Query("SELECT * FROM user_satisfaction WHERE userEmail = :email ORDER BY timestamp DESC")
    fun getSatisfactionForUserFlow(email: String): Flow<List<UserSatisfactionEntity>>

    @Query("SELECT AVG(satisfactionScore) FROM user_satisfaction")
    suspend fun getAverageSatisfaction(): Double?

    @Query("SELECT AVG(satisfactionScore) FROM user_satisfaction WHERE userEmail = :email")
    suspend fun getAverageSatisfactionForUser(email: String): Double?

    @Query("SELECT satisfactionScore, COUNT(*) as count FROM user_satisfaction GROUP BY satisfactionScore ORDER BY satisfactionScore DESC")
    suspend fun getSatisfactionDistribution(): List<SatisfactionDistribution>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSatisfaction(satisfaction: UserSatisfactionEntity): Long

    @Query("DELETE FROM user_satisfaction WHERE userEmail = :email")
    suspend fun deleteSatisfactionForUser(email: String)
}

// Projection classes for aggregate queries
data class ButtonClickCount(val eventName: String, val count: Int)
data class ServiceUsageCount(val eventName: String, val count: Int)
data class SatisfactionDistribution(val satisfactionScore: Int, val count: Int)
