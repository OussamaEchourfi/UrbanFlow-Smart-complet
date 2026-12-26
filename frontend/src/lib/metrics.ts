export function computePersistencePredictions(referenceSpeed: number, steps = 3): number[] {
  return Array.from({ length: steps }, () => referenceSpeed);
}

export function computeMae(observed: number[], predicted: number[]): number {
  if (observed.length === 0 || observed.length !== predicted.length) {
    throw new Error("Les séries observée et prédite doivent avoir la même taille non nulle.");
  }
  let sum = 0;
  for (let i = 0; i < observed.length; i += 1) {
    sum += Math.abs(observed[i] - predicted[i]);
  }
  return sum / observed.length;
}

export function computeRmse(observed: number[], predicted: number[]): number {
  if (observed.length === 0 || observed.length !== predicted.length) {
    throw new Error("Les séries observée et prédite doivent avoir la même taille non nulle.");
  }
  let sumSq = 0;
  for (let i = 0; i < observed.length; i += 1) {
    const diff = observed[i] - predicted[i];
    sumSq += diff * diff;
  }
  return Math.sqrt(sumSq / observed.length);
}
