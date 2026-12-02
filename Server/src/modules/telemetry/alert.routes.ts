import { Router } from 'express';
import { requireAuth } from '../../http/authenticate.js';
import { idParams } from '../../shared/validation.js';
import { acknowledgeAlert } from './alert.service.js';

export const alertRouter = Router();
alertRouter.use(requireAuth);

alertRouter.post('/:id/acknowledge', async (req, res) => {
  res.json(await acknowledgeAlert(idParams.parse(req.params).id, req.auth!));
});
