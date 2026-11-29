//! Lưu (flow-year) love stars, placed from the flow year's branch.
//!
//! - Hồng Loan: 紫微斗數全書 卷二 安身命例, 安红鸾天喜诀 "卯上起子逆数之": start at Mão for a
//!   Tý year and count backward to the year's branch.
//! - Thiên Hỷ: "对宫天喜不差移", the palace opposite Hồng Loan.
//! - Đào Hoa: the Vietnamese school's Đào Hoa is the engine's Hàm Trì (咸池, see
//!   `vn_school::apply_vn_school`), placed by the year branch's tam hợp group: Thân-Tý-Thìn at
//!   Dậu, Dần-Ngọ-Tuất at Mão, Tỵ-Dậu-Sửu at Ngọ, Hợi-Mão-Mùi at Tý.

use crate::domain::calendar::Branch;

/// The three lưu love stars of one flow year, each on a branch.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct LuuStars {
    pub hong_loan: Branch,
    pub thien_hy: Branch,
    pub dao_hoa: Branch,
}

impl LuuStars {
    /// `(star key, branch)` in a fixed order; the keys are the natal adjective-star keys.
    pub fn all(self) -> [(&'static str, Branch); 3] {
        [
            ("HongLoan", self.hong_loan),
            ("ThienHy", self.thien_hy),
            ("DaoHoa", self.dao_hoa),
        ]
    }
}

/// The lưu love stars of a flow year whose branch is `year`.
pub fn luu_stars(year: Branch) -> LuuStars {
    let y = index(year);
    let hong_loan = Branch::ALL[(3 + 12 - y) % 12];
    let thien_hy = Branch::ALL[(index(hong_loan) + 6) % 12];
    let dao_hoa = match year {
        Branch::Shen | Branch::Zi | Branch::Chen => Branch::You,
        Branch::Yin | Branch::Wu | Branch::Xu => Branch::Mao,
        Branch::Si | Branch::You | Branch::Chou => Branch::Wu,
        Branch::Hai | Branch::Mao | Branch::Wei => Branch::Zi,
    };
    LuuStars {
        hong_loan,
        thien_hy,
        dao_hoa,
    }
}

fn index(b: Branch) -> usize {
    Branch::ALL
        .iter()
        .position(|x| *x == b)
        .expect("a branch is in Branch::ALL")
}

#[cfg(test)]
mod tests {
    use super::*;
    use Branch::*;

    #[test]
    fn hong_loan_counts_backward_from_mao_and_thien_hy_is_opposite() {
        // 卯上起子逆数之: Tý at Mão, Sửu at Dần, ..., Ngọ at Dậu, ..., Hợi at Thìn
        let expected = [Mao, Yin, Chou, Zi, Hai, Xu, You, Shen, Wei, Wu, Si, Chen];
        for (year, hong) in Branch::ALL.iter().zip(expected) {
            let s = luu_stars(*year);
            assert_eq!(s.hong_loan, hong, "Hồng Loan of {year:?}");
            assert_eq!(
                index(s.thien_hy),
                (index(hong) + 6) % 12,
                "Thiên Hỷ opposite of {year:?}"
            );
        }
    }

    #[test]
    fn dao_hoa_follows_the_tam_hop_group() {
        for (years, dao) in [
            ([Shen, Zi, Chen], You),
            ([Yin, Wu, Xu], Mao),
            ([Si, You, Chou], Wu),
            ([Hai, Mao, Wei], Zi),
        ] {
            for y in years {
                assert_eq!(luu_stars(y).dao_hoa, dao, "Đào Hoa of {y:?}");
            }
        }
    }

    #[test]
    fn the_owner_cases_2026_and_2027() {
        // 2026 Bính Ngọ: Hồng Loan Dậu, Thiên Hỷ Mão, Đào Hoa Mão; 2027 Đinh Mùi: Thân, Dần, Tý
        assert_eq!(
            luu_stars(Wu),
            LuuStars {
                hong_loan: You,
                thien_hy: Mao,
                dao_hoa: Mao
            }
        );
        assert_eq!(
            luu_stars(Wei),
            LuuStars {
                hong_loan: Shen,
                thien_hy: Yin,
                dao_hoa: Zi
            }
        );
    }
}
