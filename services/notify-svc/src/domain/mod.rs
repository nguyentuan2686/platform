//! Pure domain: no framework or IO dependencies.
pub mod notification;
pub mod report;
pub mod revenue;
pub mod topup;

pub use notification::{Channel, DomainError, Notification, OrderPlaced, UnknownChannel};
pub use report::DailyReport;
pub use revenue::RevenueLine;
pub use topup::{Money, PaymentSucceeded, TopUp, TopUpError};
