export type Place = { id: string; name: string; country: string; region: string; lat: number; lon: number; zone: string };
export type Birth = { birth: string; zone: string; lat: number; lon: number; placeLabel: string; timeKnown: boolean };
export type Profile = { id: string; label: string; birth: Birth; houseSystem: string; birthLocked: boolean };
export type Body = { key: string; lon: number; sign: string; deg: number; house?: number; retrograde: boolean };
export type Chart = { bodies: Body[]; timeKnown: boolean; houseSystem: string; houseFallback?: string; moonSignUncertain: boolean;
  houses?: { house: number; cusp: number; sign: string }[]; angles?: { asc: { lon: number }; mc: { lon: number } };
  aspects: { a: string; b: string; type: string; orb: number }[] };
export type Reading = { sections: { id: string; status: "available" | "limited"; text: string }[];
  notices: { code: string; text: string }[]; disclaimer: string; date?: string };

export const zodiac = [
  ["Aries","Bạch Dương","bach-duong","♈","Lửa"], ["Taurus","Kim Ngưu","kim-nguu","♉","Đất"],
  ["Gemini","Song Tử","song-tu","♊","Khí"], ["Cancer","Cự Giải","cu-giai","♋","Nước"],
  ["Leo","Sư Tử","su-tu","♌","Lửa"], ["Virgo","Xử Nữ","xu-nu","♍","Đất"],
  ["Libra","Thiên Bình","thien-binh","♎","Khí"], ["Scorpio","Bọ Cạp","bo-cap","♏","Nước"],
  ["Sagittarius","Nhân Mã","nhan-ma","♐","Lửa"], ["Capricorn","Ma Kết","ma-ket","♑","Đất"],
  ["Aquarius","Bảo Bình","bao-binh","♒","Khí"], ["Pisces","Song Ngư","song-ngu","♓","Nước"],
] as const;

export const planetSymbols: Record<string, [string, string]> = {
  Sun: ["☉","Mặt Trời"], Moon: ["☽","Mặt Trăng"], Mercury: ["☿","Sao Thủy"], Venus: ["♀","Sao Kim"],
  Mars: ["♂","Sao Hỏa"], Jupiter: ["♃","Sao Mộc"], Saturn: ["♄","Sao Thổ"], Uranus: ["♅","Sao Thiên Vương"],
  Neptune: ["♆","Sao Hải Vương"], Pluto: ["♇","Sao Diêm Vương"], NorthNode: ["☊","Nút Bắc"], Chiron: ["⚷","Chiron"],
};
