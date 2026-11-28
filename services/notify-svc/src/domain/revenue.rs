//! Revenue of a period, from the `PaymentSucceeded` projection.

use super::topup::Money;

/// One package's revenue in one currency.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RevenueLine {
    pub product_code: String,
    pub count: i64,
    pub total: Money,
}
