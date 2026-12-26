const ERROR_MESSAGES: Record<string, string> = {
  WINDOW_INCOMPLETE:
    "La fenêtre historique de 48 pas (4 h) est incomplète à cet instant de référence. Choisissez un instant plus tardif.",
  NO_OBSERVATIONS:
    "Aucune observation de trafic n'est disponible en base pour cette période.",
  OBSERVATIONS_MISSING:
    "Les observations futures (+5, +10, +15 min) ne sont pas encore disponibles pour calculer l'erreur.",
  PREDICTION_FAILED:
    "La prévision a échoué ; aucune comparaison avec le réel n'est possible.",
  SENSOR_NOT_FOUND:
    "Le capteur sélectionné est introuvable dans le référentiel réseau.",
  INVALID_REFERENCE_TIME:
    "L'instant de référence doit être aligné sur un pas exact de 5 minutes (secondes à 00).",
  AI_UNAVAILABLE:
    "Le moteur d'inférence IA est momentanément inaccessible.",
  AI_TIMEOUT:
    "Le moteur d'inférence IA a dépassé le délai de réponse autorisé.",
  CIRCUIT_OPEN:
    "Le disjoncteur vers le moteur d'inférence IA est ouvert suite à des erreurs répétées. Réessayez dans quelques secondes.",
  AI_MODEL_NOT_LOADED:
    "Le modèle demandé n'est pas chargé dans le service d'inférence IA.",
  SERVICE_UNAVAILABLE:
    "Un microservice aval est temporairement indisponible.",
  GATEWAY_TIMEOUT:
    "La passerelle a expiré en attendant la réponse du service aval.",
  RATE_LIMITED:
    "Trop de requêtes ont été envoyées. Veuillez patienter avant de réessayer.",
  FORBIDDEN:
    "Accès refusé : vos droits ne permettent pas cette opération.",
  UNAUTHORIZED:
    "Votre session a expiré ou n'est pas authentifiée. Veuillez vous reconnecter.",
  INVALID_CREDENTIALS:
    "Identifiant ou mot de passe incorrect.",
};

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly traceId: string;
  readonly retryAfter?: number;

  constructor(params: {
    status: number;
    code: string;
    message: string;
    traceId: string;
    retryAfter?: number;
  }) {
    super(params.message);
    this.name = "ApiError";
    this.status = params.status;
    this.code = params.code;
    this.traceId = params.traceId;
    this.retryAfter = params.retryAfter;
  }
}

export function getErrorMessage(code: string | undefined | null, retryAfter?: number): string {
  if (code && ERROR_MESSAGES[code]) {
    if (code === "RATE_LIMITED" && retryAfter && retryAfter > 0) {
      return `Trop de requêtes ont été envoyées. Veuillez patienter ${retryAfter} s avant de réessayer.`;
    }
    return ERROR_MESSAGES[code];
  }
  return "Une erreur inattendue est survenue lors de la communication avec le serveur.";
}

export function formatErrorWithTrace(
  code: string | undefined | null,
  traceId?: string | null,
  retryAfter?: number
): { title: string; traceRef: string | null } {
  return {
    title: getErrorMessage(code, retryAfter),
    traceRef: traceId && traceId.trim() ? `Réf. : ${traceId.trim()}` : null,
  };
}
