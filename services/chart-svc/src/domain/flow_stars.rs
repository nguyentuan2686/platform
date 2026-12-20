//! Lưu (flow-year) stars, placed from the flow year's branch.
//!
//! - Hồng Loan: 紫微斗數全書 卷二 安身命例, 安红鸾天喜诀 "卯上起子逆数之": start at Mão for a
//!   Tý year and count backward to the year's branch.
//! - Thiên Hỷ: "对宫天喜不差移", the palace opposite Hồng Loan.
//! - Đào Hoa: the Vietnamese school's Đào Hoa is the engine's Hàm Trì (咸池, see
//!   `vn_school::apply_vn_school`), placed by the year branch's tam hợp group: Thân-Tý-Thìn at
//!   Dậu, Dần-Ngọ-Tuất at Mão, Tỵ-Dậu-Sửu at Ngọ, Hợi-Mão-Mùi at Tý.
//! - The Thái Tuế ring: 紫微斗數全書 卷二 安身命例, 安丧门白虎吊客官府四飞星诀
//!   "流年太岁前二位是丧门，后二位是吊客，丧门对照安白虎". Lưu Thái Tuế sits on the year's own
//!   branch (+0), Tang Môn two ahead (+2), Điếu Khách two behind (+10, that is −2) and Bạch Hổ
//!   opposite Tang Môn (+8).

use crate::domain::calendar::Branch;

/// The seven lưu stars of one flow year, each on a branch: three love stars and the four
/// stars of the Thái Tuế ring.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct LuuStars {
    pub hong_loan: Branch,
    pub thien_hy: Branch,
    pub dao_hoa: Branch,
    pub thai_tue: Branch,
    pub tang_mon: Branch,
    pub bach_ho: Branch,
    pub dieu_khach: Branch,
}

impl LuuStars {
    /// `(star key, branch)` in a fixed order. Love stars use the natal adjective-star keys;
    /// Tang Môn, Bạch Hổ, Điếu Khách use the natal Tuế Tiền ring keys; Thái Tuế is `ThaiTue`
    /// (the natal ring calls that god `TueKien`).
    pub fn all(self) -> [(&'static str, Branch); 7] {
        [
            ("HongLoan", self.hong_loan),
            ("ThienHy", self.thien_hy),
            ("DaoHoa", self.dao_hoa),
            ("ThaiTue", self.thai_tue),
            ("TangMon", self.tang_mon),
            ("BachHo", self.bach_ho),
            ("DieuKhach", self.dieu_khach),
        ]
    }
}

/// The lưu stars of a flow year whose branch is `year`.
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
        thai_tue: year,
        tang_mon: Branch::ALL[(y + 2) % 12],
        bach_ho: Branch::ALL[(y + 8) % 12],
        dieu_khach: Branch::ALL[(y + 10) % 12],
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
    fn thai_tue_ring_offsets() {
        // 流年太岁前二位是丧门，后二位是吊客，丧门对照安白虎: +0, +2, +8, +10 from the year
        for year in Branch::ALL {
            let s = luu_stars(year);
            let y = index(year);
            assert_eq!(s.thai_tue, year, "Thái Tuế of {year:?}");
            assert_eq!(index(s.tang_mon), (y + 2) % 12, "Tang Môn of {year:?}");
            assert_eq!(index(s.bach_ho), (y + 8) % 12, "Bạch Hổ of {year:?}");
            assert_eq!(index(s.dieu_khach), (y + 10) % 12, "Điếu Khách of {year:?}");
            assert_eq!(
                index(s.bach_ho),
                (index(s.tang_mon) + 6) % 12,
                "Bạch Hổ opposite Tang Môn in {year:?}"
            );
        }
    }

    #[test]
    fn the_owner_cases_2026_and_2027() {
        // 2026 Bính Ngọ: Hồng Loan Dậu, Thiên Hỷ Mão, Đào Hoa Mão; Thái Tuế Ngọ, Tang Môn Thân,
        // Bạch Hổ Dần, Điếu Khách Thìn. 2027 Đinh Mùi: Thân, Dần, Tý; Mùi, Dậu, Mão, Tỵ.
        assert_eq!(
            luu_stars(Wu),
            LuuStars {
                hong_loan: You,
                thien_hy: Mao,
                dao_hoa: Mao,
                thai_tue: Wu,
                tang_mon: Shen,
                bach_ho: Yin,
                dieu_khach: Chen,
            }
        );
        assert_eq!(
            luu_stars(Wei),
            LuuStars {
                hong_loan: Shen,
                thien_hy: Yin,
                dao_hoa: Zi,
                thai_tue: Wei,
                tang_mon: You,
                bach_ho: Mao,
                dieu_khach: Si,
            }
        );
    }

    #[test]
    fn all_lists_the_seven_keys_in_order() {
        let keys: Vec<&str> = luu_stars(Wei).all().iter().map(|(k, _)| *k).collect();
        assert_eq!(
            keys,
            [
                "HongLoan",
                "ThienHy",
                "DaoHoa",
                "ThaiTue",
                "TangMon",
                "BachHo",
                "DieuKhach"
            ]
        );
    }
}
