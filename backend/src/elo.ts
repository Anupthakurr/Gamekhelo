export const DEFAULT_RATING = 1000;
export const MIN_RATING = 100;

export function tierFromRating(rating: number): string {
  if (rating >= 2350) return 'Legend';
  if (rating >= 2150) return 'Grandmaster';
  if (rating >= 1950) return 'Master';
  if (rating >= 1750) return 'Diamond';
  if (rating >= 1550) return 'Platinum';
  if (rating >= 1350) return 'Gold';
  if (rating >= 1150) return 'Silver';
  return 'Bronze';
}

export function computeElo(ratingA: number, ratingB: number, scoreA: number, kFactor = 32) {
  const expectedA = 1 / (1 + Math.pow(10, (ratingB - ratingA) / 400));
  const expectedB = 1 - expectedA;
  const newRatingA = Math.max(MIN_RATING, ratingA + Math.round(kFactor * (scoreA - expectedA)));
  const newRatingB = Math.max(MIN_RATING, ratingB + Math.round(kFactor * (1 - scoreA - expectedB)));
  return {
    newRatingA,
    newRatingB,
    deltaA: newRatingA - ratingA,
    deltaB: newRatingB - ratingB,
  };
}
